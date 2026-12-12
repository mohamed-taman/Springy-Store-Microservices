package com.siriusxi.cloud.infra.auth.server.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.http.MediaType;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.ClientAuthenticationMethod;
import org.springframework.security.oauth2.server.authorization.OAuth2AuthorizationService;
import org.springframework.security.oauth2.server.authorization.client.InMemoryRegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClient;
import org.springframework.security.oauth2.server.authorization.client.RegisteredClientRepository;
import org.springframework.security.oauth2.server.authorization.settings.AuthorizationServerSettings;
import org.springframework.security.oauth2.server.authorization.settings.ClientSettings;
import org.springframework.security.oauth2.server.authorization.settings.TokenSettings;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.LoginUrlAuthenticationEntryPoint;
import org.springframework.security.web.util.matcher.MediaTypeRequestMatcher;

import java.time.Duration;
import java.util.UUID;

/**
 * Configures the Spring Security 7 OAuth 2.1 Authorization Server endpoints, registered clients,
 * and endpoint paths to match the existing gateway routing.
 *
 * @author Mohamed Taman
 * @since 5.0
 */
@Configuration
public class AuthorizationServerConfiguration {

  private static final Duration ACCESS_TOKEN_TTL = Duration.ofSeconds(600_000_000);
  private static final String REDIRECT_URI = "http://my.redirect.uri";
  private static final String CLIENT_SECRET = "secret";

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public SecurityFilterChain authorizationServerSecurityFilterChain(HttpSecurity http)
      throws Exception {
    http.oauth2AuthorizationServer(
            authorizationServer -> {
              http.securityMatcher(authorizationServer.getEndpointsMatcher());
              authorizationServer.oidc(Customizer.withDefaults());
            })
        .authorizeHttpRequests(authorize -> authorize.anyRequest().authenticated())
        .oauth2ResourceServer(resourceServer -> resourceServer.jwt(Customizer.withDefaults()))
        .exceptionHandling(
            exceptions ->
                exceptions.defaultAuthenticationEntryPointFor(
                    new LoginUrlAuthenticationEntryPoint("/login"),
                    new MediaTypeRequestMatcher(MediaType.TEXT_HTML)));

    return http.build();
  }

  @Bean
  OAuth2AuthorizationService authorizationService(RegisteredClientRepository clients) {
    return new ExpiringAuthorizationService(clients);
  }

  @Bean
  public RegisteredClientRepository registeredClientRepository(PasswordEncoder passwordEncoder) {
    RegisteredClient reader = buildClient("reader", passwordEncoder, "product:read");
    RegisteredClient writer =
        buildClient("writer", passwordEncoder, "product:read", "product:write");
    RegisteredClient noScopes = buildClient("noscopes", passwordEncoder, "none");

    return new InMemoryRegisteredClientRepository(reader, writer, noScopes);
  }

  @Bean
  public AuthorizationServerSettings authorizationServerSettings() {
    // Keep endpoints under /oauth/** and /.well-known/jwks.json to match existing gateway routes
    // and resource-server configuration.
    return AuthorizationServerSettings.builder()
        .authorizationEndpoint("/oauth/authorize")
        .tokenEndpoint("/oauth/token")
        .tokenIntrospectionEndpoint("/oauth/introspect")
        .tokenRevocationEndpoint("/oauth/revoke")
        .jwkSetEndpoint("/.well-known/jwks.json")
        .build();
  }

  private static RegisteredClient buildClient(
      String clientId, PasswordEncoder passwordEncoder, String... scopes) {
    RegisteredClient.Builder builder =
        RegisteredClient.withId(UUID.nameUUIDFromBytes(clientId.getBytes()).toString())
            .clientId(clientId)
            // Encode per client so InMemoryRegisteredClientRepository sees distinct secret strings.
            .clientSecret(passwordEncoder.encode(CLIENT_SECRET))
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_BASIC)
            .clientAuthenticationMethod(ClientAuthenticationMethod.CLIENT_SECRET_POST)
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .authorizationGrantType(AuthorizationGrantType.REFRESH_TOKEN)
            .authorizationGrantType(AuthorizationGrantType.CLIENT_CREDENTIALS)
            .redirectUri(REDIRECT_URI)
            .clientSettings(ClientSettings.builder().requireAuthorizationConsent(true).build())
            .tokenSettings(TokenSettings.builder().accessTokenTimeToLive(ACCESS_TOKEN_TTL).build());

    for (String scope : scopes) {
      builder.scope(scope);
    }

    return builder.build();
  }
}
