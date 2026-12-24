package com.enterprise.platform.iam.config;

import com.enterprise.platform.iam.mapper.IamAuthMapper;
import com.enterprise.platform.iam.security.JwtAuthenticationFilter;
import com.enterprise.platform.iam.security.JwtService;
import com.enterprise.platform.iam.security.RestAccessDeniedHandler;
import com.enterprise.platform.iam.security.RestAuthenticationEntryPoint;
import com.enterprise.platform.iam.service.PermissionService;
import com.enterprise.platform.iam.store.AuthStore;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Stateless Stage 3 Security filter chain: permit login/captcha/refresh/health/docs (and the
 * dev-only test endpoints when the self-test switch is on); require authentication for everything
 * else.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
@EnableConfigurationProperties(SecurityProperties.class)
public class SecurityConfig {

  private final JwtService jwtService;
  private final AuthStore authStore;
  private final PermissionService permissionService;
  private final IamAuthMapper authMapper;
  private final RestAuthenticationEntryPoint authenticationEntryPoint;
  private final RestAccessDeniedHandler accessDeniedHandler;
  private final boolean testEnabled;

  public SecurityConfig(
      JwtService jwtService,
      AuthStore authStore,
      PermissionService permissionService,
      IamAuthMapper authMapper,
      RestAuthenticationEntryPoint authenticationEntryPoint,
      RestAccessDeniedHandler accessDeniedHandler,
      @Value("${platform.test.enabled:false}") boolean testEnabled) {
    this.jwtService = jwtService;
    this.authStore = authStore;
    this.permissionService = permissionService;
    this.authMapper = authMapper;
    this.authenticationEntryPoint = authenticationEntryPoint;
    this.accessDeniedHandler = accessDeniedHandler;
    this.testEnabled = testEnabled;
  }

  @Bean
  public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
    http.csrf(AbstractHttpConfigurer::disable)
        .formLogin(AbstractHttpConfigurer::disable)
        .httpBasic(AbstractHttpConfigurer::disable)
        .logout(AbstractHttpConfigurer::disable)
        .sessionManagement(
            session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
        .exceptionHandling(
            exceptions ->
                exceptions
                    .authenticationEntryPoint(authenticationEntryPoint)
                    .accessDeniedHandler(accessDeniedHandler))
        .authorizeHttpRequests(
            authorize -> {
              authorize
                  .requestMatchers(
                      "/auth/login",
                      "/auth/captcha",
                      "/auth/refresh",
                      "/actuator/health",
                      "/actuator/health/**",
                      "/actuator/info",
                      "/actuator/prometheus",
                      "/swagger-ui.html",
                      "/swagger-ui/**",
                      "/v3/api-docs",
                      "/v3/api-docs/**",
                      "/webjars/**",
                      "/error",
                      "/files/signed-download",
                      "/ws/**",
                      // Stage 12-1: signed open API (verified by OpenApiSignatureFilter),
                      // OAuth2 endpoints (JWT for authorize, client secret for token),
                      // and the public developer docs.
                      "/open/api/**",
                      "/open/oauth/**",
                      "/open/docs",
                      "/open/docs/**",
                      // Stage 12-2: billing public endpoints are verified by HMAC callback
                      // signature or the signed FileStorage URL, never by a bearer token.
                      "/billing/public/**")
                  .permitAll();
              if (testEnabled) {
                authorize.requestMatchers("/test/**").permitAll();
              }
              authorize.anyRequest().authenticated();
            })
        .addFilterBefore(
            new JwtAuthenticationFilter(jwtService, authStore, permissionService, authMapper),
            UsernamePasswordAuthenticationFilter.class);
    return http.build();
  }

  @Bean
  public PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }
}
