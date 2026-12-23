package com.enterprise.platform.iam.service;

import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.dto.AuthDtos.CaptchaResponse;
import com.enterprise.platform.iam.store.AuthStore;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.UUID;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Service;

/** Generates a PNG captcha and stores its answer under auth:captcha:{uuid} for two minutes. */
@Service
public class CaptchaService {

  private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
  private static final SecureRandom RANDOM = new SecureRandom();

  private final AuthStore authStore;
  private final Duration ttl;

  public CaptchaService(AuthStore authStore, SecurityProperties properties) {
    this.authStore = authStore;
    this.ttl = Duration.ofSeconds(properties.captchaTtlSeconds());
  }

  public CaptchaResponse create() {
    String uuid = UUID.randomUUID().toString();
    String code = randomCode(4);
    authStore.storeCaptcha(uuid, code, ttl);
    return new CaptchaResponse(uuid, renderPngBase64(code));
  }

  private String randomCode(int length) {
    StringBuilder code = new StringBuilder(length);
    for (int i = 0; i < length; i++) {
      code.append(ALPHABET[RANDOM.nextInt(ALPHABET.length)]);
    }
    return code.toString();
  }

  private String renderPngBase64(String code) {
    int width = 132;
    int height = 44;
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D graphics = image.createGraphics();
    try {
      graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      graphics.setColor(new Color(244, 247, 251));
      graphics.fillRect(0, 0, width, height);
      for (int i = 0; i < 6; i++) {
        graphics.setColor(randomColor(90, 80));
        graphics.drawLine(
            RANDOM.nextInt(width),
            RANDOM.nextInt(height),
            RANDOM.nextInt(width),
            RANDOM.nextInt(height));
      }
      graphics.setFont(new Font(Font.SANS_SERIF, Font.BOLD, 28));
      for (int i = 0; i < code.length(); i++) {
        graphics.setColor(randomColor(130, 10));
        graphics.drawString(String.valueOf(code.charAt(i)), 12 + i * 27, 30 + RANDOM.nextInt(7));
      }
    } finally {
      graphics.dispose();
    }
    try (ByteArrayOutputStream output = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", output);
      return Base64.getEncoder().encodeToString(output.toByteArray());
    } catch (IOException ex) {
      throw new IllegalStateException("Could not encode captcha image", ex);
    }
  }

  private Color randomColor(int range, int minimum) {
    return new Color(
        minimum + RANDOM.nextInt(range),
        minimum + RANDOM.nextInt(range),
        minimum + RANDOM.nextInt(range));
  }
}
