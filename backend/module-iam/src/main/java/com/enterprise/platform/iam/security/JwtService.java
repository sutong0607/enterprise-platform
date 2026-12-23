package com.enterprise.platform.iam.security;

import com.enterprise.platform.iam.config.SecurityProperties;
import com.enterprise.platform.iam.util.HashUtils;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Collection;
import java.util.Date;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.crypto.SecretKey;
import org.springframework.stereotype.Service;

/** Signs and validates short-lived access JWTs with HMAC-SHA256 (JJWT 0.13.0). */
@Service
public class JwtService {

  private static final String ACCESS_TOKEN_TYPE = "access";

  private final SecretKey signingKey;
  private final long accessTokenSeconds;

  public JwtService(SecurityProperties properties) {
    String secret = properties.jwt().secret();
    if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < 32) {
      throw new IllegalStateException(
          "platform.security.jwt.secret must contain at least 32 bytes of UTF-8 data");
    }
    this.signingKey = Keys.hmacShaKeyFor(secret.getBytes(StandardCharsets.UTF_8));
    this.accessTokenSeconds = properties.jwt().accessTokenSeconds();
  }

  public IssuedAccessToken issueAccessToken(
      long userId, long tenantId, String username, Collection<String> permissions) {
    List<String> sorted =
        permissions == null
            ? List.of()
            : permissions.stream().filter(Objects::nonNull).distinct().sorted().toList();
    Instant now = Instant.now();
    Instant expiresAt = now.plusSeconds(accessTokenSeconds);
    String jti = UUID.randomUUID().toString();
    String permDigest = HashUtils.sha256Hex(String.join("\n", sorted));
    String token =
        Jwts.builder()
            .subject(Long.toString(userId))
            .id(jti)
            .claim("userId", userId)
            .claim("tenantId", tenantId)
            .claim("username", username)
            .claim("permissions", sorted)
            .claim("permDigest", permDigest)
            .claim("tokenType", ACCESS_TOKEN_TYPE)
            .issuedAt(Date.from(now))
            .expiration(Date.from(expiresAt))
            .signWith(signingKey, Jwts.SIG.HS256)
            .compact();
    return new IssuedAccessToken(token, jti, expiresAt, accessTokenSeconds);
  }

  public AccessTokenClaims parseAccessToken(String rawToken) {
    Claims claims =
        Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(rawToken).getPayload();
    if (!ACCESS_TOKEN_TYPE.equals(claims.get("tokenType", String.class))) {
      throw new IllegalArgumentException("JWT is not an access token");
    }
    String jti = claims.getId();
    Date expiration = claims.getExpiration();
    String username = claims.get("username", String.class);
    if (jti == null || expiration == null || username == null) {
      throw new IllegalArgumentException("JWT is missing required claims");
    }
    Object rawPermissions = claims.get("permissions");
    List<String> permissions =
        rawPermissions instanceof Collection<?> collection
            ? collection.stream().map(String::valueOf).toList()
            : List.of();
    return new AccessTokenClaims(
        longClaim(claims, "userId"),
        longClaim(claims, "tenantId"),
        username,
        jti,
        permissions,
        expiration.toInstant());
  }

  public long remainingSeconds(Instant expiresAt) {
    return Math.max(0L, expiresAt.getEpochSecond() - Instant.now().getEpochSecond());
  }

  private long longClaim(Claims claims, String name) {
    Object value = claims.get(name);
    if (value instanceof Number number) {
      return number.longValue();
    }
    throw new IllegalArgumentException("JWT is missing numeric claim: " + name);
  }

  public record IssuedAccessToken(
      String token, String jti, Instant expiresAt, long expiresInSeconds) {}

  public record AccessTokenClaims(
      long userId,
      long tenantId,
      String username,
      String jti,
      List<String> permissions,
      Instant expiresAt) {}
}
