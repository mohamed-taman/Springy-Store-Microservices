package com.siriusxi.cloud.infra.auth.server.config;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.github.benmanes.caffeine.cache.Expiry;
import com.github.benmanes.caffeine.cache.Scheduler;
import com.github.benmanes.caffeine.cache.Ticker;
import org.springframework.security.crypto.codec.Utf8;
import org.springframework.security.oauth2.core.OAuth2Token;
import org.springframework.security.oauth2.core.endpoint.OAuth2ParameterNames;
import org.springframework.security.oauth2.core.oidc.OidcIdToken;
import org.springframework.security.oauth2.core.oidc.endpoint.OidcParameterNames;
import org.springframework.security.oauth2.server.authorization.OAuth2Authorization;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationCode;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.OAuth2TokenType;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.stream.Stream;

final class ExpiringAuthorizationService implements OAuth2AuthorizationService {

  private final Cache<String, OAuth2Authorization> pending;
  private final Cache<String, OAuth2Authorization> issued;

  ExpiringAuthorizationService(RegisteredClientRepository clients) {
    this(clients, Clock.systemUTC(), Ticker.systemTicker());
  }

  ExpiringAuthorizationService(RegisteredClientRepository clients, Clock clock, Ticker ticker) {
    pending = Caffeine.newBuilder()
        .maximumSize(100)
        .scheduler(Scheduler.systemScheduler())
        .ticker(ticker)
        .expireAfter(Expiry.writing((String id, OAuth2Authorization authorization) ->
            authorizationCodeLifetime(clients, authorization, clock.instant())))
        .build();
    issued = Caffeine.newBuilder()
        .scheduler(Scheduler.systemScheduler())
        .ticker(ticker)
        .expireAfter(Expiry.writing((String id, OAuth2Authorization authorization) ->
            remainingLifetime(authorization, clock.instant())))
        .build();
  }

  @Override
  public void save(OAuth2Authorization authorization) {
    if (authorization.getAccessToken() == null) {
      pending.put(authorization.getId(), authorization);
    }
    else {
      issued.put(authorization.getId(), authorization);
      pending.invalidate(authorization.getId());
    }
  }

  @Override
  public void remove(OAuth2Authorization authorization) {
    issued.asMap().remove(authorization.getId(), authorization);
    pending.asMap().remove(authorization.getId(), authorization);
  }

  @Override
  public OAuth2Authorization findById(String id) {
    OAuth2Authorization authorization = issued.getIfPresent(id);
    return authorization != null ? authorization : pending.getIfPresent(id);
  }

  @Override
  public OAuth2Authorization findByToken(String token, OAuth2TokenType tokenType) {
    return Stream.concat(issued.asMap().values().stream(), pending.asMap().values().stream())
        .filter(authorization -> matches(authorization, token, tokenType))
        .findFirst()
        .orElse(null);
  }

  private static Duration authorizationCodeLifetime(
      RegisteredClientRepository clients, OAuth2Authorization authorization, Instant now) {
    if (authorization.getToken(OAuth2AuthorizationCode.class) != null) {
      return remainingLifetime(authorization, now);
    }
    // Consent state has no token yet. Give it the same lifetime as an authorization code.
    var client = clients.findById(authorization.getRegisteredClientId());
    return client != null ? client.getTokenSettings().getAuthorizationCodeTimeToLive() : Duration.ZERO;
  }

  private static Duration remainingLifetime(OAuth2Authorization authorization, Instant now) {
    Instant expiry = Stream.of(
            authorization.getToken(OAuth2AuthorizationCode.class), authorization.getAccessToken(),
            authorization.getRefreshToken(), authorization.getToken(OidcIdToken.class))
        .filter(Objects::nonNull)
        .map(OAuth2Authorization.Token::getToken)
        .map(OAuth2Token::getExpiresAt)
        .filter(Objects::nonNull)
        .max(Instant::compareTo)
        .orElse(now);
    return expiry.isAfter(now) ? Duration.between(now, expiry) : Duration.ZERO;
  }

  private static boolean matches(
      OAuth2Authorization authorization, String token, OAuth2TokenType tokenType) {
    return (allows(tokenType, OAuth2ParameterNames.STATE)
            && Utf8.isEqual(authorization.getAttribute(OAuth2ParameterNames.STATE), token))
        || matches(authorization.getToken(OAuth2AuthorizationCode.class), token, tokenType, OAuth2ParameterNames.CODE)
        || matches(authorization.getAccessToken(), token, tokenType, OAuth2ParameterNames.ACCESS_TOKEN)
        || matches(authorization.getRefreshToken(), token, tokenType, OAuth2ParameterNames.REFRESH_TOKEN)
        || matches(authorization.getToken(OidcIdToken.class), token, tokenType, OidcParameterNames.ID_TOKEN);
  }

  private static boolean matches(
      OAuth2Authorization.Token<?> entry, String token, OAuth2TokenType tokenType, String expectedType) {
    return entry != null && allows(tokenType, expectedType)
        && Utf8.isEqual(entry.getToken().getTokenValue(), token);
  }

  private static boolean allows(OAuth2TokenType tokenType, String expectedType) {
    return tokenType == null || expectedType.equals(tokenType.getValue());
  }
}
