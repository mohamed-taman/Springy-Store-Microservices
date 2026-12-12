package com.siriusxi.ms.store.pcs;

import com.siriusxi.ms.store.api.composite.dto.ProductAggregate;
import com.siriusxi.ms.store.api.composite.dto.RecommendationSummary;
import com.siriusxi.ms.store.api.composite.dto.ReviewSummary;
import com.siriusxi.ms.store.api.core.product.dto.Product;
import com.siriusxi.ms.store.api.core.recommendation.dto.Recommendation;
import com.siriusxi.ms.store.api.core.review.dto.Review;
import com.siriusxi.ms.store.api.event.Event;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webtestclient.autoconfigure.AutoConfigureWebTestClient;
import org.springframework.cloud.stream.binder.test.OutputDestination;
import org.springframework.cloud.stream.binder.test.TestChannelBinderConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.messaging.Message;
import org.springframework.test.web.reactive.server.WebTestClient;
import reactor.core.publisher.Mono;

import static com.siriusxi.ms.store.api.event.Event.Type.CREATE;
import static com.siriusxi.ms.store.api.event.Event.Type.DELETE;
import static com.siriusxi.ms.store.pcs.IsSameEvent.sameEventExceptCreatedAt;
import static java.nio.charset.StandardCharsets.UTF_8;
import static java.util.Collections.singletonList;
import static org.hamcrest.MatcherAssert.assertThat;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT;
import static org.springframework.http.HttpStatus.OK;

@Import(TestChannelBinderConfiguration.class)
@AutoConfigureWebTestClient
@SpringBootTest(
    webEnvironment = RANDOM_PORT,
    /*
     In this Spring integration test class,
     configure TestSecurityConfig to override the
     existing security configuration.
    */
    classes = {StoreServiceApplication.class, TestSecurityConfig.class},
    properties = {
            "spring.main.allow-bean-definition-overriding: true",
            "eureka.client.enabled: false",
            "spring.cloud.config.enabled: false",
            "spring.cloud.stream.output-bindings: output-products;output-recommendations;output-reviews",
            "spring.cloud.stream.bindings.output-products.destination: products",
            "spring.cloud.stream.bindings.output-recommendations.destination: recommendations",
            "spring.cloud.stream.bindings.output-reviews.destination: reviews"
    })
class MessagingTests {

  public static final String BASE_URL = "/store/api/v1/products";

  @Autowired private WebTestClient client;
  @Autowired private OutputDestination output;

  @Test
  public void createCompositeProduct1() {

    ProductAggregate composite = new ProductAggregate(1, "name", 1, null, null, null);
    postAndVerifyProduct(composite);

    // Assert one expected new product events queued up
    Event<Integer, Product> expectedEvent =
        new Event<>(
            CREATE,
            composite.productId(),
            new Product(composite.productId(), composite.name(), composite.weight(), null));
    assertEvent("products", expectedEvent);

    // Assert none recommendations and review events
    assertNull(output.receive(0, "recommendations"));
    assertNull(output.receive(0, "reviews"));
  }

  @Test
  public void createCompositeProduct2() {

    ProductAggregate composite =
        new ProductAggregate(
            1,
            "name",
            1,
            singletonList(new RecommendationSummary(1, "a", 1, "c")),
            singletonList(new ReviewSummary(1, "a", "s", "c")),
            null);

    postAndVerifyProduct(composite);

    // Assert one create product event queued up
    Event<Integer, Product> expectedProductEvent =
        new Event<>(
            CREATE,
            composite.productId(),
            new Product(composite.productId(), composite.name(), composite.weight(), null));
    assertEvent("products", expectedProductEvent);

    // Assert one create recommendation event queued up
    RecommendationSummary rec = composite.recommendations().get(0);
    Event<Integer, Recommendation> expectedRecommendationEvent =
        new Event<>(
            CREATE,
            composite.productId(),
            new Recommendation(
                composite.productId(),
                rec.recommendationId(),
                rec.author(),
                rec.rate(),
                rec.content(),
                null));
    assertEvent("recommendations", expectedRecommendationEvent);

    // Assert one create review event queued up
    ReviewSummary rev = composite.reviews().get(0);
    Event<Integer, Review> expectedReviewEvent =
        new Event<>(
            CREATE,
            composite.productId(),
            new Review(
                composite.productId(),
                rev.reviewId(),
                rev.author(),
                rev.subject(),
                rev.content(),
                null));

    assertEvent("reviews", expectedReviewEvent);
  }

  @Test
  public void deleteCompositeProduct() {

    deleteAndVerifyProduct(1);

    // Assert one delete product event queued up
    Event<Integer, Product> expectedEvent = new Event<>(DELETE, 1, null);

    assertEvent("products", expectedEvent);

    // Assert one delete recommendation event queued up
    Event<Integer, Product> expectedRecommendationEvent = new Event<>(DELETE, 1, null);
    assertEvent("recommendations", expectedRecommendationEvent);

    // Assert one delete review event queued up
    Event<Integer, Product> expectedReviewEvent = new Event<>(DELETE, 1, null);
    assertEvent("reviews", expectedReviewEvent);
  }

  private void assertEvent(String destination, Event<?, ?> expected) {
    Message<byte[]> message = output.receive(1000, destination);
    assertNotNull(message, "Expected an event on " + destination);
    assertThat(new String(message.getPayload(), UTF_8), sameEventExceptCreatedAt(expected));
    assertNull(output.receive(0, destination), "Unexpected extra event on " + destination);
  }

  private void postAndVerifyProduct(ProductAggregate compositeProduct) {
    client
        .post()
        .uri(BASE_URL)
        .body(Mono.just(compositeProduct), ProductAggregate.class)
        .exchange()
        .expectStatus()
        .isEqualTo(OK);
  }

  private void deleteAndVerifyProduct(int productId) {
    client
        .delete()
        .uri(BASE_URL + "/" + productId)
        .exchange()
        .expectStatus()
        .isEqualTo(OK);
  }
}
