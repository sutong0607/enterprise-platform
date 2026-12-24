package com.enterprise.platform.file.controller;

import com.enterprise.platform.file.service.FileQueryService;
import com.enterprise.platform.file.service.FileQueryService.SignedDownload;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Public signed-download endpoint. Authentication is the HMAC signature + expiry embedded in the
 * URL (see FileUrlSigner), so the security filter permits only this path without a bearer token.
 */
@RestController
@RequestMapping("/files/signed-download")
public class FileSignedDownloadController {

  private final FileQueryService fileQueryService;

  public FileSignedDownloadController(FileQueryService fileQueryService) {
    this.fileQueryService = fileQueryService;
  }

  @GetMapping
  public void download(
      @RequestParam long tenantId,
      @RequestParam long fileId,
      @RequestParam long expires,
      @RequestParam(required = false) String signature,
      @RequestParam(required = false) String variant,
      @RequestParam(required = false) Integer width,
      @RequestParam(required = false) Integer height,
      HttpServletResponse response)
      throws IOException {
    SignedDownload download =
        fileQueryService.openSigned(tenantId, fileId, variant, width, height, expires, signature);
    response.setContentType(
        download.contentType() == null ? "application/octet-stream" : download.contentType());
    response.setContentLengthLong(download.size());
    response.setHeader(
        HttpHeaders.CONTENT_DISPOSITION,
        ContentDisposition.attachment()
            .filename(download.originalName(), StandardCharsets.UTF_8)
            .build()
            .toString());
    try (InputStream in = download.stream()) {
      in.transferTo(response.getOutputStream());
      response.flushBuffer();
    }
  }
}
