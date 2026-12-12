package com.siriusxi.cloud.infra.eds;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.resttestclient.TestRestTemplate;
import org.springframework.boot.resttestclient.autoconfigure.AutoConfigureTestRestTemplate;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import tools.jackson.databind.JsonNode;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;

@AutoConfigureTestRestTemplate
@SpringBootTest(
    webEnvironment = RANDOM_PORT,
    properties = {
      "eureka.client.register-with-eureka: false",
      "eureka.client.fetch-registry: false",
      "management.health.rabbit.enabled=false",
      "app.eureka.user: mt",
      "app.eureka.pass: p"
    })
class EurekaDiscoveryServerTests {

  @Value("${app.eureka.user}")
  private String username;

  @Value("${app.eureka.pass}")
  private String password;

  private TestRestTemplate testRestTemplate;
  private TestRestTemplate anonymousClient;

  @Autowired
  public void setTestRestTemplate(TestRestTemplate testRestTemplate) {
    this.anonymousClient = testRestTemplate;
    this.testRestTemplate = testRestTemplate.withBasicAuth(username, password);
  }

  @Test
  public void catalogLoads() {

    String expectedResponseBody =
        "{\"applications\":{\"versions__delta\":\"1\","
            + "\"apps__hashcode\":\"\",\"application\":[]}}";
    ResponseEntity<String> entity = testRestTemplate.getForEntity("/eureka/apps", String.class);
    assertEquals(HttpStatus.OK, entity.getStatusCode());
    assertEquals(expectedResponseBody, entity.getBody());
  }

  @Test
  public void healthy() {
    ResponseEntity<JsonNode> entity = testRestTemplate.getForEntity("/actuator/health", JsonNode.class);
    assertEquals(HttpStatus.OK, entity.getStatusCode());
    assertEquals("UP", entity.getBody().path("status").asString());
  }

  @Test
  void catalogRequiresAuthentication() {
    ResponseEntity<String> entity = anonymousClient.getForEntity("/eureka/apps", String.class);
    assertEquals(HttpStatus.UNAUTHORIZED, entity.getStatusCode());
  }

  @Test
  void authenticatedHeartbeatReachesRegistryWithoutCsrfToken() {
    ResponseEntity<Void> entity = testRestTemplate.exchange(
        "/eureka/apps/UNREGISTERED/missing", HttpMethod.PUT, HttpEntity.EMPTY, Void.class);
    assertEquals(HttpStatus.NOT_FOUND, entity.getStatusCode());
  }
}
