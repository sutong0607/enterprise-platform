package com.enterprise.platform.file.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.enterprise.platform.common.api.PageResult;
import com.enterprise.platform.common.exception.BusinessException;
import com.enterprise.platform.common.exception.ErrorCode;
import com.enterprise.platform.common.exception.UnauthenticatedException;
import com.enterprise.platform.common.tenant.CurrentUser;
import com.enterprise.platform.common.tenant.TenantContext;
import com.enterprise.platform.file.config.FileProperties;
import com.enterprise.platform.file.dto.FileDtos.DownloadUrlView;
import com.enterprise.platform.file.dto.FileDtos.FileStatsView;
import com.enterprise.platform.file.dto.FileDtos.FileView;
import com.enterprise.platform.file.dto.FileDtos.ThumbnailView;
import com.enterprise.platform.file.entity.SysFileEntity;
import com.enterprise.platform.file.mapper.SysFileMapper;
import com.enterprise.platform.file.service.FileUrlSigner.SignedUrl;
import com.enterprise.platform.file.storage.FileStorage;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import net.coobird.thumbnailator.Thumbnails;
import org.springframework.stereotype.Service;

/** File listing, recycle bin, signed download URLs and image thumbnails. */
@Service
public class FileQueryService {

  private static final Map<String, String> SORTS =
      Map.of(
          "createdAt", "created_at",
          "updatedAt", "updated_at",
          "fileSize", "file_size",
          "originalName", "original_name",
          "id", "id");

  private static final Set<String> THUMBNAIL_EXTENSIONS =
      Set.of("jpg", "jpeg", "png", "gif", "bmp");

  private final FileProperties properties;
  private final FileStorage storage;
  private final SysFileMapper fileMapper;
  private final FileUrlSigner signer;

  public FileQueryService(
      FileProperties properties,
      FileStorage storage,
      SysFileMapper fileMapper,
      FileUrlSigner signer) {
    this.properties = properties;
    this.storage = storage;
    this.fileMapper = fileMapper;
    this.signer = signer;
  }

  public PageResult<FileView> listActive(
      long page, long size, String keyword, String extension, String sortBy, String sortOrder) {
    QueryWrapper<SysFileEntity> wrapper =
        new QueryWrapper<SysFileEntity>()
            .eq("tenant_id", tenantId())
            .eq("upload_status", "SUCCESS");
    String kw = trimToNull(keyword);
    if (kw != null) {
      wrapper.and(w -> w.like("original_name", kw).or().like("file_name", kw));
    }
    String ext = trimToNull(extension);
    if (ext != null) {
      wrapper.eq("extension", ext.toLowerCase(Locale.ROOT));
    }
    applySort(wrapper, sortBy, sortOrder);
    Page<SysFileEntity> query = new Page<>(Math.max(page, 1), clampSize(size));
    Page<SysFileEntity> result = fileMapper.selectPage(query, wrapper);
    List<FileView> views = result.getRecords().stream().map(FileView::from).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public PageResult<FileView> listTrash(long page, long size, String keyword) {
    Page<SysFileEntity> query = new Page<>(Math.max(page, 1), clampSize(size));
    Page<SysFileEntity> result =
        fileMapper.selectDeletedPage(query, tenantId(), trimToNull(keyword));
    List<FileView> views = result.getRecords().stream().map(FileView::from).toList();
    return PageResult.of(views, result.getTotal(), result.getCurrent(), result.getSize());
  }

  public FileStatsView stats() {
    Map<String, Object> active = fileMapper.stats(tenantId(), 0);
    Map<String, Object> trash = fileMapper.stats(tenantId(), 1);
    return new FileStatsView(
        longValue(active, "total"),
        longValue(active, "totalSize"),
        longValue(trash, "total"),
        longValue(trash, "totalSize"));
  }

  public FileView get(long id) {
    return FileView.from(requireActive(id));
  }

  public DownloadUrlView downloadUrl(long id) {
    SysFileEntity file = requireActive(id);
    return downloadUrlFor(file, null);
  }

  public DownloadUrlView downloadUrlFor(SysFileEntity file, Duration ttlOverride) {
    long ttlSeconds =
        ttlOverride == null
            ? Math.max(1, properties.downloadUrlSeconds())
            : ttlOverride.toSeconds();
    SignedUrl signed =
        signer.sign(
            file.getTenantId(),
            file.getId(),
            null,
            null,
            null,
            Duration.ofSeconds(Math.max(1, ttlSeconds)));
    return new DownloadUrlView(
        signed.url(),
        LocalDateTime.ofInstant(
            Instant.ofEpochSecond(signed.expiresEpochSeconds()), ZoneId.systemDefault()),
        Math.max(1, ttlSeconds));
  }

  public ThumbnailView thumbnail(long id, int width, int height) {
    SysFileEntity file = requireActive(id);
    int max = Math.max(16, properties.thumbnailMaxDimension());
    int w = width <= 0 ? 200 : width;
    int h = height <= 0 ? 200 : height;
    if (w < 16 || h < 16 || w > max || h > max) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "缩略图尺寸必须在 16~" + max + " 像素之间");
    }
    if (!THUMBNAIL_EXTENSIONS.contains(file.getExtension())) {
      throw new BusinessException(ErrorCode.PARAM_ERROR, "该文件类型不支持生成缩略图");
    }
    String thumbKey = thumbKey(file, w, h);
    if (!storage.objectExists(file.getBucket(), thumbKey)) {
      try (InputStream in = storage.getObject(file.getBucket(), file.getObjectKey())) {
        BufferedImage image = Thumbnails.of(in).size(w, h).keepAspectRatio(true).asBufferedImage();
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
          if (!ImageIO.write(image, "png", out)) {
            throw new IOException("no png writer");
          }
          storage.putObject(file.getBucket(), thumbKey, out.toByteArray(), "image/png");
        }
      } catch (BusinessException ex) {
        throw ex;
      } catch (Exception ex) {
        throw new BusinessException(ErrorCode.BUSINESS_ERROR, "图片解析失败，无法生成缩略图");
      }
    }
    SignedUrl signed =
        signer.sign(
            file.getTenantId(),
            file.getId(),
            "thumb",
            w,
            h,
            Duration.ofSeconds(Math.max(1, properties.downloadUrlSeconds())));
    return new ThumbnailView(
        signed.url(),
        LocalDateTime.ofInstant(
            Instant.ofEpochSecond(signed.expiresEpochSeconds()), ZoneId.systemDefault()),
        Math.max(1, properties.downloadUrlSeconds()),
        w,
        h);
  }

  public FileView softDelete(long id) {
    SysFileEntity file = requireActive(id);
    fileMapper.deleteById(file.getId());
    return FileView.from(file);
  }

  public FileView restore(long id) {
    long tenant = tenantId();
    SysFileEntity file = fileMapper.findDeletedById(tenant, id);
    if (file == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "回收站中不存在该文件");
    }
    if (!storage.objectExists(file.getBucket(), file.getObjectKey())) {
      throw new BusinessException(ErrorCode.BUSINESS_ERROR, "原文件对象已不存在，无法恢复");
    }
    fileMapper.restoreById(tenant, id, userId());
    SysFileEntity restored = fileMapper.selectById(id);
    if (restored == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件恢复失败");
    }
    return FileView.from(restored);
  }

  /** Remove the object and the database row. Only rows already in the recycle bin may be purged. */
  public void purge(long id) {
    long tenant = tenantId();
    SysFileEntity file = fileMapper.findDeletedById(tenant, id);
    if (file == null) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "回收站中不存在该文件，请先将文件移入回收站");
    }
    storage.removeObject(file.getBucket(), file.getObjectKey());
    int removed = fileMapper.purgeHard(id, tenant);
    if (removed == 0) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "回收站中不存在该文件");
    }
  }

  /** Opens the object for a signed download after validating the HMAC signature and expiry. */
  public SignedDownload openSigned(
      long tenantId,
      long fileId,
      String variant,
      Integer width,
      Integer height,
      long expires,
      String signature) {
    if (expires < Instant.now().getEpochSecond()) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "下载链接已过期，请重新获取");
    }
    if (!signer.verify(tenantId, fileId, variant, width, height, expires, signature)) {
      throw new BusinessException(ErrorCode.FORBIDDEN, "下载链接无效");
    }
    CurrentUser previous = TenantContext.get();
    TenantContext.set(new CurrentUser(0L, tenantId, "signed-download"));
    try {
      SysFileEntity file = fileMapper.selectById(fileId);
      if (file == null || !"SUCCESS".equals(file.getUploadStatus())) {
        throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在或已被删除");
      }
      if ("thumb".equals(variant)) {
        int max = Math.max(16, properties.thumbnailMaxDimension());
        if (width == null
            || height == null
            || width < 16
            || height < 16
            || width > max
            || height > max) {
          throw new BusinessException(ErrorCode.PARAM_ERROR, "缩略图尺寸不合法");
        }
        String key = thumbKey(file, width, height);
        if (!storage.objectExists(file.getBucket(), key)) {
          throw new BusinessException(ErrorCode.NOT_FOUND, "缩略图不存在");
        }
        return new SignedDownload(
            storage.getObject(file.getBucket(), key),
            storage.objectSize(file.getBucket(), key),
            "image/png",
            "thumb-" + file.getOriginalName() + ".png");
      }
      return new SignedDownload(
          storage.getObject(file.getBucket(), file.getObjectKey()),
          file.getFileSize(),
          file.getContentType(),
          file.getOriginalName());
    } finally {
      TenantContext.set(previous);
    }
  }

  private String thumbKey(SysFileEntity file, int width, int height) {
    return "thumbs/" + file.getId() + "/" + width + "x" + height + ".png";
  }

  private SysFileEntity requireActive(long id) {
    SysFileEntity file = fileMapper.selectById(id);
    if (file == null || !"SUCCESS".equals(file.getUploadStatus())) {
      throw new BusinessException(ErrorCode.NOT_FOUND, "文件不存在或无权访问");
    }
    return file;
  }

  private void applySort(QueryWrapper<SysFileEntity> wrapper, String sortBy, String sortOrder) {
    String column = SORTS.getOrDefault(sortBy == null ? "" : sortBy.trim(), "created_at");
    boolean asc = "asc".equalsIgnoreCase(sortOrder == null ? "" : sortOrder.trim());
    wrapper.orderBy(true, asc, column);
    wrapper.orderByDesc("id");
  }

  private long clampSize(long size) {
    if (size < 1) {
      return 10L;
    }
    return Math.min(size, 100L);
  }

  private String trimToNull(String value) {
    if (value == null) {
      return null;
    }
    String trimmed = value.trim();
    return trimmed.isEmpty() ? null : trimmed;
  }

  private long longValue(Map<String, Object> row, String key) {
    if (row == null) {
      return 0L;
    }
    for (Map.Entry<String, Object> entry : row.entrySet()) {
      if (entry.getKey() != null && entry.getKey().equalsIgnoreCase(key)) {
        Object value = entry.getValue();
        return value instanceof Number number ? number.longValue() : 0L;
      }
    }
    return 0L;
  }

  private long tenantId() {
    Long tenantId = TenantContext.getTenantId();
    if (tenantId == null) {
      throw new UnauthenticatedException();
    }
    return tenantId;
  }

  private long userId() {
    CurrentUser user = TenantContext.get();
    if (user == null) {
      throw new UnauthenticatedException();
    }
    return user.userId();
  }

  /** Streamed stream plus response metadata for a verified signed download. */
  public record SignedDownload(
      InputStream stream, long size, String contentType, String originalName) {}
}
