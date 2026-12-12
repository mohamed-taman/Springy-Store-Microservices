package com.siriusxi.cloud.infra.cs;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.boot.test.context.SpringBootTest;
import tools.jackson.databind.JsonNode;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.OK;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

@AutoConfigureTestRestTemplate
@SpringBootTest(
    webEnvironment = RANDOM_PORT,
    properties = {"spring.profiles.active=native", "spring.security.user.name=test-user",
        "spring.security.user.password=test-password", "encrypt.key=test-key"})
class CentralizedConfigServerTests {
  @Autowired TestRestTemplate client;

  @Test
  void encryptionRequiresAuthenticationAndAcceptsBasicAuthWithoutCsrfToken() {
    assertThat(client.postForEntity("/encrypt", "test-value", String.class).getStatusCode())
        .isEqualTo(UNAUTHORIZED);

    assertThat(client.withBasicAuth("test-user", "test-password")
        .postForEntity("/encrypt", "test-value", String.class).getStatusCode())
        .isEqualTo(OK);
  }

  @ParameterizedTest
  @ValueSource(strings = {"gateway", "store"})
  void dockerConfigurationUsesTheInternalAuthorizationServer(String application) {
    var response = client.withBasicAuth("test-user", "test-password")
        .getForEntity("/{application}/docker", JsonNode.class, application);

    assertThat(response.getStatusCode()).isEqualTo(OK);
    assertThat(response.getBody().path("propertySources")
        .findValuesAsString("spring.security.oauth2.resourceserver.jwt.jwk-set-uri"))
        .containsExactly("http://${app.auth-server.host}:${app.auth-server.port}/.well-known/jwks.json");
  }
}
