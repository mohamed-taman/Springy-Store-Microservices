package com.siriusxi.cloud.infra.auth.server;

import com.nimbusds.jose.jwk.RSAKey;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.interfaces.RSAPublicKey;
import java.util.Base64;
import java.util.List;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Tests for {@link AuthorizationServer}
 *
 * @author Mohamed Taman
 * @since 5.0
 */
@SpringBootTest(properties = "spring.config.location=classpath:/authorization-server-test.yml")
@AutoConfigureMockMvc
class AuthorizationServerTests {

  private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

  @Autowired MockMvc mvc;
  @Autowired JwtDecoder jwtDecoder;
  @Autowired KeyPair keyPair;

  @Test
  void requestTokenWhenUsingClientCredentialsGrantTypeThenOk() throws Exception {
    String readerBody =
        this.mvc
            .perform(
                post("/oauth/token")
                    .param("grant_type", "client_credentials")
                    .param("scope", "product:read")
                    .header("Authorization", basicAuth("reader", "secret")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.access_token").isString())
            .andExpect(jsonPath("$.token_type").value("Bearer"))
            .andExpect(jsonPath("$.scope").value("product:read"))
            .andReturn()
            .getResponse()
            .getContentAsString();

    Jwt readerJwt = this.jwtDecoder.decode(extractAccessToken(readerBody));
    assertEquals("reader", readerJwt.getSubject());
    assertEquals(List.of("product:read"), readerJwt.getClaimAsStringList("scope"));

    String writerBody =
        this.mvc
            .perform(
                post("/oauth/token")
                    .param("grant_type", "client_credentials")
                    .param("scope", "product:read product:write")
                    .header("Authorization", basicAuth("writer", "secret")))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.access_token").isString())
            .andExpect(jsonPath("$.token_type").value("Bearer"))
            .andExpect(jsonPath("$.scope", containsString("product:read")))
            .andExpect(jsonPath("$.scope", containsString("product:write")))
            .andReturn()
            .getResponse()
            .getContentAsString();

    Jwt writerJwt = this.jwtDecoder.decode(extractAccessToken(writerBody));
    assertEquals("writer", writerJwt.getSubject());
    assertTrue(writerJwt.getClaimAsStringList("scope").containsAll(List.of("product:read", "product:write")));
  }

  @Test
  void requestTokenWhenScopeNotAllowedOrPasswordGrantThenBadRequest() throws Exception {
    this.mvc
        .perform(
            post("/oauth/token")
                .param("grant_type", "client_credentials")
                .param("scope", "product:write")
                .header("Authorization", basicAuth("reader", "secret")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("invalid_scope"));

    this.mvc
        .perform(
            post("/oauth/token")
                .param("grant_type", "password")
                .param("username", "taman")
                .param("password", "password")
                .header("Authorization", basicAuth("writer", "secret")))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error").value("unsupported_grant_type"));
  }

  @Test
  void requestJwkSetWhenUsingDefaultsThenOkWithoutPrivateFields() throws Exception {
    RSAKey expectedPublicJwk = new RSAKey.Builder((RSAPublicKey) this.keyPair.getPublic()).build();

    this.mvc
        .perform(get("/.well-known/jwks.json"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.keys[0].kty").value("RSA"))
        .andExpect(jsonPath("$.keys[0].n").value(expectedPublicJwk.getModulus().toString()))
        .andExpect(jsonPath("$.keys[0].e").value(expectedPublicJwk.getPublicExponent().toString()))
        .andExpect(jsonPath("$.keys[0].d").doesNotExist())
        .andExpect(jsonPath("$.keys[0].p").doesNotExist())
        .andExpect(jsonPath("$.keys[0].q").doesNotExist())
        .andExpect(jsonPath("$.keys[0].dp").doesNotExist())
        .andExpect(jsonPath("$.keys[0].dq").doesNotExist())
        .andExpect(jsonPath("$.keys[0].qi").doesNotExist());
  }

  @Test
  void requestActuatorHealthWhenUsingDefaultsThenOk() throws Exception {
    this.mvc
        .perform(get("/actuator/health"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.status").value("UP"));
  }

  private static String basicAuth(String clientId, String secret) {
    String raw = clientId + ":" + secret;
    return "Basic " + Base64.getEncoder().encodeToString(raw.getBytes(StandardCharsets.UTF_8));
  }

  private static String extractAccessToken(String responseBody) {
    JsonNode json = JSON_MAPPER.readTree(responseBody);
    return json.path("access_token").asString();
  }
}
