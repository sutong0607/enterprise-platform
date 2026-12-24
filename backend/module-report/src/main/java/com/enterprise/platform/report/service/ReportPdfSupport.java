package com.enterprise.platform.report.service;

import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.GraphicsEnvironment;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Minimal dependency-free PDF export: each A4 page is painted with Java2D (Chinese fonts are
 * resolved from the host), encoded as JPEG and embedded into a hand-written PDF 1.4 document. Used
 * for image/table style PDF exports as allowed by the Stage 11 brief.
 */
@Component
public class ReportPdfSupport {

  private static final int PAGE_W = 1240;
  private static final int PAGE_H = 1754;
  private static final int MARGIN = 60;
  private static final float PDF_W = 595f;
  private static final float PDF_H = 842f;

  public record Section(
      String title, String subtitle, List<String> columns, List<List<String>> rows) {}

  private String fontFamily;

  /** Renders the sections into a paginated image-based PDF. */
  public byte[] render(String documentTitle, String documentSubtitle, List<Section> sections) {
    fontFamily = resolveFontFamily();
    List<BufferedImage> pages = new ArrayList<>();
    Pager pager = new Pager(pages, documentTitle, documentSubtitle);
    for (Section section : sections) {
      pager.section(section);
    }
    if (pages.isEmpty()) {
      pager.newPage();
      pager.finishPage();
    }
    List<byte[]> jpegs = new ArrayList<>(pages.size());
    for (BufferedImage image : pages) {
      try {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        if (!ImageIO.write(image, "jpg", baos)) {
          throw new IllegalStateException("JPEG writer unavailable");
        }
        jpegs.add(baos.toByteArray());
      } catch (Exception ex) {
        throw new IllegalStateException("PDF 图像编码失败：" + ex.getMessage(), ex);
      }
    }
    return writePdf(jpegs, PAGE_W, PAGE_H);
  }

  private String resolveFontFamily() {
    String[] candidates = {
      "PingFang SC",
      "Hiragino Sans GB",
      "Microsoft YaHei",
      "Noto Sans CJK SC",
      "Noto Sans SC",
      "Source Han Sans SC",
      "WenQuanYi Micro Hei",
      "Heiti SC",
      "STHeiti",
      "Dialog",
      "SansSerif"
    };
    try {
      List<String> available =
          List.of(GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames());
      for (String candidate : candidates) {
        if (available.contains(candidate)) {
          return candidate;
        }
      }
    } catch (RuntimeException ignored) {
      // fall through to the logical Dialog font
    }
    return "Dialog";
  }

  private Font font(int style, int size) {
    return new Font(fontFamily, style, size);
  }

  private final class Pager {
    private final List<BufferedImage> pages;
    private final String documentTitle;
    private final String documentSubtitle;
    private BufferedImage image;
    private Graphics2D g;
    private int y;
    private int pageNumber;

    Pager(List<BufferedImage> pages, String documentTitle, String documentSubtitle) {
      this.pages = pages;
      this.documentTitle = documentTitle;
      this.documentSubtitle = documentSubtitle;
    }

    void newPage() {
      if (image != null) {
        finishPage();
      }
      image = new BufferedImage(PAGE_W, PAGE_H, BufferedImage.TYPE_INT_RGB);
      g = image.createGraphics();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, PAGE_W, PAGE_H);
      g.setColor(Color.BLACK);
      pageNumber = pages.size() + 1;
      g.setFont(font(Font.BOLD, 30));
      g.drawString(
          clip(documentTitle, g.getFontMetrics(), PAGE_W - 2 * MARGIN), MARGIN, MARGIN + 4);
      g.setFont(font(Font.PLAIN, 15));
      g.setColor(new Color(90, 90, 90));
      g.drawString(
          clip(
              documentSubtitle + "    第 " + pageNumber + " 页",
              g.getFontMetrics(),
              PAGE_W - 2 * MARGIN),
          MARGIN,
          MARGIN + 30);
      g.setColor(new Color(180, 180, 180));
      g.drawLine(MARGIN, MARGIN + 44, PAGE_W - MARGIN, MARGIN + 44);
      y = MARGIN + 80;
    }

    void finishPage() {
      if (g == null) {
        return;
      }
      g.dispose();
      pages.add(image);
      image = null;
      g = null;
    }

    void section(Section section) {
      if (image == null) {
        newPage();
      }
      g.setColor(new Color(20, 20, 20));
      g.setFont(font(Font.BOLD, 21));
      g.drawString(clip(section.title(), g.getFontMetrics(), PAGE_W - 2 * MARGIN), MARGIN, y);
      y += 26;
      if (section.subtitle() != null && !section.subtitle().isBlank()) {
        g.setFont(font(Font.PLAIN, 14));
        g.setColor(new Color(110, 110, 110));
        g.drawString(clip(section.subtitle(), g.getFontMetrics(), PAGE_W - 2 * MARGIN), MARGIN, y);
        y += 22;
      }
      g.setColor(Color.BLACK);
      int columns = section.columns() == null ? 0 : section.columns().size();
      if (columns == 0) {
        g.setFont(font(Font.PLAIN, 16));
        g.drawString("（无数据）", MARGIN, y + 16);
        y += 40;
        return;
      }
      int[] widths = columnWidths(section);
      tableHeader(section.columns(), widths, 16);
      List<List<String>> rows = section.rows() == null ? List.of() : section.rows();
      int rowHeight = 34;
      for (List<String> row : rows) {
        if (y + rowHeight > PAGE_H - 70) {
          newPage();
          tableHeader(section.columns(), widths, 16);
        }
        g.setFont(font(Font.PLAIN, 15));
        g.setColor(new Color(40, 40, 40));
        int x = MARGIN;
        for (int c = 0; c < columns; c++) {
          String text = c < row.size() && row.get(c) != null ? row.get(c) : "";
          g.drawString(clip(text, g.getFontMetrics(), widths[c] - 12), x + 6, y + rowHeight - 10);
          x += widths[c];
        }
        g.setColor(new Color(225, 225, 225));
        g.drawLine(MARGIN, y + rowHeight, PAGE_W - MARGIN, y + rowHeight);
        y += rowHeight;
      }
      y += 28;
      if (y > PAGE_H - 150) {
        newPage();
      }
    }

    private void tableHeader(List<String> columns, int[] widths, int height) {
      g.setColor(new Color(236, 242, 250));
      g.fillRect(MARGIN, y, PAGE_W - 2 * MARGIN, height + 8);
      g.setColor(new Color(30, 60, 120));
      g.setFont(font(Font.BOLD, 15));
      int x = MARGIN;
      for (int c = 0; c < columns.size(); c++) {
        g.drawString(clip(columns.get(c), g.getFontMetrics(), widths[c] - 12), x + 6, y + height);
        x += widths[c];
      }
      y += height + 10;
      g.setColor(new Color(150, 150, 150));
      g.drawLine(MARGIN, y - 2, PAGE_W - MARGIN, y - 2);
      g.setColor(Color.BLACK);
    }

    private int[] columnWidths(Section section) {
      int columns = section.columns().size();
      int usable = PAGE_W - 2 * MARGIN;
      int[] natural = new int[columns];
      Font headerFont = font(Font.BOLD, 15);
      FontMetrics headerMetrics = g.getFontMetrics(headerFont);
      FontMetrics cellMetrics = g.getFontMetrics(font(Font.PLAIN, 15));
      for (int c = 0; c < columns; c++) {
        int width = headerMetrics.stringWidth(String.valueOf(section.columns().get(c))) + 20;
        int sample = 0;
        for (List<String> row : section.rows()) {
          if (sample++ > 120) {
            break;
          }
          String value = c < row.size() ? row.get(c) : "";
          width = Math.max(width, cellMetrics.stringWidth(value == null ? "" : value) + 24);
        }
        natural[c] = Math.max(70, width);
      }
      int total = 0;
      for (int w : natural) {
        total += w;
      }
      int[] widths = new int[columns];
      if (total <= usable) {
        int extra = usable - total;
        int each = extra / columns;
        for (int c = 0; c < columns; c++) {
          widths[c] = natural[c] + each + (c == columns - 1 ? extra - each * columns : 0);
        }
      } else {
        int assigned = 0;
        for (int c = 0; c < columns - 1; c++) {
          widths[c] = Math.max(50, (int) ((long) natural[c] * usable / total));
          assigned += widths[c];
        }
        widths[columns - 1] = Math.max(50, usable - assigned);
      }
      int sum = 0;
      for (int w : widths) {
        sum += w;
      }
      if (sum != usable && sum > 0) {
        widths[columns - 1] = Math.max(40, widths[columns - 1] + (usable - sum));
      }
      return widths;
    }

    private String clip(String text, FontMetrics metrics, int maxWidth) {
      String value = text == null ? "" : text.replace('\n', ' ').replace('\r', ' ');
      if (value.length() > 300) {
        value = value.substring(0, 300);
      }
      if (metrics.stringWidth(value) <= maxWidth) {
        return value;
      }
      String suffix = "…";
      int end = value.length();
      while (end > 0 && metrics.stringWidth(value.substring(0, end) + suffix) > maxWidth) {
        end--;
      }
      return end <= 0 ? suffix : value.substring(0, end) + suffix;
    }
  }

  /** Writes a minimal PDF 1.4 with one DCTDecode image per page. */
  private byte[] writePdf(List<byte[]> jpegs, int imageWidth, int imageHeight) {
    int pageCount = jpegs.size();
    int objectCount = 2 + pageCount * 3;
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    List<Integer> offsets = new ArrayList<>(objectCount + 1);
    for (int i = 0; i <= objectCount; i++) {
      offsets.add(0);
    }
    write(out, "%PDF-1.4\n%\u00e2\u00e3\u00cf\u00d3\n");

    int catalogId = 1;
    int pagesId = 2;
    offsets.set(catalogId, out.size());
    write(out, catalogId + " 0 obj\n<< /Type /Catalog /Pages " + pagesId + " 0 R >>\nendobj\n");

    StringBuilder kids = new StringBuilder();
    for (int i = 0; i < pageCount; i++) {
      kids.append(3 + i * 3).append(" 0 R ");
    }
    offsets.set(pagesId, out.size());
    write(
        out,
        pagesId
            + " 0 obj\n<< /Type /Pages /Kids ["
            + kids.toString().trim()
            + "] /Count "
            + pageCount
            + " >>\nendobj\n");

    for (int i = 0; i < pageCount; i++) {
      int pageId = 3 + i * 3;
      int contentId = pageId + 1;
      int imageId = pageId + 2;
      byte[] jpeg = jpegs.get(i);
      offsets.set(pageId, out.size());
      write(
          out,
          pageId
              + " 0 obj\n<< /Type /Page /Parent "
              + pagesId
              + " 0 R /MediaBox [0 0 "
              + fmt(PDF_W)
              + " "
              + fmt(PDF_H)
              + "] /Resources << /XObject << /Im"
              + i
              + " "
              + imageId
              + " 0 R >> >> /Contents "
              + contentId
              + " 0 R >>\nendobj\n");
      String content = "q " + fmt(PDF_W) + " 0 0 " + fmt(PDF_H) + " 0 0 cm /Im" + i + " Do Q\n";
      byte[] contentBytes = content.getBytes(StandardCharsets.US_ASCII);
      offsets.set(contentId, out.size());
      write(
          out,
          contentId
              + " 0 obj\n<< /Length "
              + contentBytes.length
              + " >>\nstream\n"
              + content
              + "endstream\nendobj\n");
      offsets.set(imageId, out.size());
      write(
          out,
          imageId
              + " 0 obj\n<< /Type /XObject /Subtype /Image /Width "
              + imageWidth
              + " /Height "
              + imageHeight
              + " /ColorSpace /DeviceRGB /BitsPerComponent 8 /Filter /DCTDecode /Length "
              + jpeg.length
              + " >>\nstream\n");
      out.write(jpeg, 0, jpeg.length);
      write(out, "\nendstream\nendobj\n");
    }
    int xref = out.size();
    StringBuilder xrefBuilder = new StringBuilder();
    xrefBuilder.append("xref\n0 ").append(objectCount + 1).append('\n');
    xrefBuilder.append("0000000000 65535 f \n");
    for (int i = 1; i <= objectCount; i++) {
      xrefBuilder.append(String.format(Locale.ROOT, "%010d 00000 n \n", offsets.get(i)));
    }
    xrefBuilder
        .append("trailer\n<< /Size ")
        .append(objectCount + 1)
        .append(" /Root 1 0 R >>\nstartxref\n")
        .append(xref)
        .append("\n%%EOF\n");
    write(out, xrefBuilder.toString());
    return out.toByteArray();
  }

  private String fmt(float value) {
    return String.format(Locale.ROOT, "%.2f", value).replaceAll("\\.00$", "");
  }

  private void write(ByteArrayOutputStream out, String text) {
    byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
    out.write(bytes, 0, bytes.length);
  }
}
