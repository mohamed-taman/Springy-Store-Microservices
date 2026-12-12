package com.siriusxi.cloud.infra.auth.server.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2RefreshToken;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class ExpiringAuthorizationServiceTests {

  @Test
  void removesExpiredAuthorizationButPreservesOneWithAUsableRefreshToken() {
    var client = RegisteredClient.withId("client")
        .clientId("client")
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .redirectUri("https://example.test/callback")
        .build();
    Instant now = Instant.parse("2026-01-01T00:00:00Z");
    Instant issuedAt = now.minusSeconds(120);
    Instant expired = now.minusSeconds(60);
    var ticker = new AtomicLong();
    var service = new ExpiringAuthorizationService(
        new InMemoryRegisteredClientRepository(client), Clock.fixed(now, ZoneOffset.UTC), ticker::get);
    var accessToken = new OAuth2AccessToken(
        OAuth2AccessToken.TokenType.BEARER, "access", issuedAt, expired);
    var authorization = OAuth2Authorization.withRegisteredClient(client)
        .principalName("user")
        .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
        .accessToken(accessToken)
        .refreshToken(new OAuth2RefreshToken("refresh", issuedAt, now.plusSeconds(60)))
        .build();

    service.save(authorization);

    assertSame(authorization, service.findByToken("refresh", OAuth2TokenType.REFRESH_TOKEN));

    ticker.set(Duration.ofSeconds(61).toNanos());

    assertNull(service.findById(authorization.getId()));
    assertNull(service.findByToken("access", OAuth2TokenType.ACCESS_TOKEN));
    assertNull(service.findByToken("refresh", OAuth2TokenType.REFRESH_TOKEN));
  }
}
