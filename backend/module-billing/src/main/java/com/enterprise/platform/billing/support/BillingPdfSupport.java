package com.enterprise.platform.billing.support;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/** Minimal single-page PDF 1.4 writer for invoice artifacts (Helvetica, ASCII-safe lines). */
public final class BillingPdfSupport {

  private BillingPdfSupport() {}

  public static byte[] pdf(List<String> lines) {
    StringBuilder content = new StringBuilder();
    content.append("BT\n/F1 11 Tf\n50 790 Td\n15 TL\n");
    int count = 0;
    for (String line : lines) {
      if (count >= 45) {
        break;
      }
      content.append('(').append(escape(ascii(line))).append(") Tj\nT*\n");
      count++;
    }
    content.append("ET\n");
    byte[] contentBytes = content.toString().getBytes(StandardCharsets.ISO_8859_1);

    ByteArrayOutputStream out = new ByteArrayOutputStream();
    int[] offsets = new int[6];
    write(out, "%PDF-1.4\n");
    offsets[1] = out.size();
    write(out, "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n");
    offsets[2] = out.size();
    write(out, "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n");
    offsets[3] = out.size();
    write(
        out,
        "3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R "
            + "/Resources << /Font << /F1 5 0 R >> >> >>\nendobj\n");
    offsets[4] = out.size();
    write(out, "4 0 obj\n<< /Length " + contentBytes.length + " >>\nstream\n");
    out.write(contentBytes, 0, contentBytes.length);
    write(out, "endstream\nendobj\n");
    offsets[5] = out.size();
    write(out, "5 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n");
    int xref = out.size();
    StringBuilder table = new StringBuilder("xref\n0 6\n0000000000 65535 f \n");
    for (int i = 1; i <= 5; i++) {
      table.append(String.format("%010d 00000 n \n", offsets[i]));
    }
    write(out, table.toString());
    write(out, "trailer\n<< /Size 6 /Root 1 0 R >>\nstartxref\n" + xref + "\n%%EOF\n");
    return out.toByteArray();
  }

  private static String ascii(String value) {
    StringBuilder sb = new StringBuilder();
    for (char c : value.toCharArray()) {
      sb.append(c >= 32 && c <= 126 ? c : '?');
    }
    return sb.toString();
  }

  private static String escape(String value) {
    return value.replace("\\", "\\\\").replace("(", "\\(").replace(")", "\\)");
  }

  private static void write(ByteArrayOutputStream out, String text) {
    byte[] bytes = text.getBytes(StandardCharsets.ISO_8859_1);
    out.write(bytes, 0, bytes.length);
  }
}
