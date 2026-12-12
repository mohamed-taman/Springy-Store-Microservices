package com.siriusxi.ms.store.pcs.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.siriusxi.ms.store.api.core.product.ProductService;
import com.siriusxi.ms.store.api.core.product.dto.Product;
import com.siriusxi.ms.store.api.core.recommendation.RecommendationService;
import com.siriusxi.ms.store.api.core.recommendation.dto.Recommendation;
import com.siriusxi.ms.store.api.core.review.ReviewService;
import com.siriusxi.ms.store.api.core.review.dto.Review;
import com.siriusxi.ms.store.api.event.Event;
import com.siriusxi.ms.store.util.exceptions.InvalidInputException;
import com.siriusxi.ms.store.util.exceptions.NotFoundException;
import com.siriusxi.ms.store.util.http.HttpErrorInfo;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.cloud.stream.function.StreamBridge;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import org.springframework.web.util.UriComponentsBuilder;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.time.Duration;

import static com.siriusxi.ms.store.api.event.Event.Type.CREATE;
import static com.siriusxi.ms.store.api.event.Event.Type.DELETE;
import static java.lang.String.valueOf;
import static org.springframework.integration.support.MessageBuilder.withPayload;
import static reactor.core.publisher.Flux.empty;

@Component
public class StoreIntegration implements ProductService, RecommendationService, ReviewService {

  private static final Logger log = LogManager.getLogger(StoreIntegration.class);

  private static final String OUTPUT_PRODUCTS = "output-products";
  private static final String OUTPUT_RECOMMENDATIONS = "output-recommendations";
  private static final String OUTPUT_REVIEWS = "output-reviews";

  private final String PRODUCT_ID_QUERY_PARAM = "?productId=";
  private final WebClient.Builder webClientBuilder;
  private final ObjectMapper mapper;
  private final StreamBridge streamBridge;
  private final String productServiceUrl;
  private final String recommendationServiceUrl;
  private final String reviewServiceUrl;
  private final int productServiceTimeoutSec;
  private WebClient webClient;

  @Autowired
  public StoreIntegration(
          WebClient.Builder webClientBuilder,
          ObjectMapper mapper,
          StreamBridge streamBridge,
          @Value("${app.product-service.host}") String productServiceHost,
          @Value("${app.recommendation-service.host}") String recommendationServiceHost,
          @Value("${app.review-service.host}") String reviewServiceHost,
          @Value("${app.product-service.timeoutSec}") int productServiceTimeoutSec) {

    this.webClientBuilder = webClientBuilder;
    this.mapper = mapper;
    this.streamBridge = streamBridge;
    this.productServiceTimeoutSec = productServiceTimeoutSec;

    var http = "http://";

    productServiceUrl = http.concat(productServiceHost);
    recommendationServiceUrl = http.concat(recommendationServiceHost);
    reviewServiceUrl = http.concat(reviewServiceHost);
  }

  @Override
  public Product createProduct(Product body) {
    log.debug("Publishing a create event for a new product {}",body.toString());
    streamBridge.send(OUTPUT_PRODUCTS, withPayload(new Event<>(CREATE, body.getProductId(), body)).build());
    return body;
  }

  @Retry(name = "product")
  @CircuitBreaker(name = "product")
  @Override
  public Mono<Product> getProduct(int productId, int delay, int faultPercent) {

  var url = UriComponentsBuilder
          .fromUriString(productServiceUrl
          .concat("/products/")
          .concat("{productId}?delay={delay}&faultPercent={faultPercent}"))
          .build(productId, delay, faultPercent);

    log.debug("Will call the getProduct API on URL: {}", url);

    return getWebClient()
            .get().uri(url)
            .retrieve().bodyToMono(Product.class)
            .onErrorMap(WebClientResponseException.class, this::handleException)
            .timeout(Duration.ofSeconds(productServiceTimeoutSec));
  }

  @Override
  public void deleteProduct(int productId) {
    log.debug("Publishing a delete event for product id {}", productId);
    streamBridge.send(OUTPUT_PRODUCTS, withPayload(new Event<>(DELETE, productId, null)).build());
  }

  @Override
  public Recommendation createRecommendation(Recommendation body) {
    log.debug("Publishing a create event for a new recommendation {}",body.toString());

    streamBridge.send(OUTPUT_RECOMMENDATIONS, withPayload(new Event<>(CREATE, body.getProductId(), body)).build());

    return body;
  }

  @Override
  public Flux<Recommendation> getRecommendations(int productId) {

    var url = recommendationServiceUrl
            .concat("/recommendations")
            .concat(PRODUCT_ID_QUERY_PARAM)
            .concat(valueOf(productId));

    log.debug("Will call the getRecommendations API on URL: {}", url);

    /* Return an empty result if something goes wrong to make it possible
       for the composite service to return partial responses
    */
    return getWebClient()
            .get()
            .uri(url)
            .retrieve()
            .bodyToFlux(Recommendation.class)
            .log()
            .onErrorResume(error -> empty());
  }

  @Override
  public void deleteRecommendations(int productId) {
    streamBridge.send(OUTPUT_RECOMMENDATIONS, withPayload(new Event<>(DELETE, productId, null)).build());
  }

  @Override
  public Review createReview(Review body) {
    streamBridge.send(OUTPUT_REVIEWS, withPayload(new Event<>(CREATE, body.getProductId(), body)).build());
    return body;
  }

  @Override
  public Flux<Review> getReviews(int productId) {

    var url = reviewServiceUrl
            .concat("/reviews")
            .concat(PRODUCT_ID_QUERY_PARAM)
            .concat(valueOf(productId));

    log.debug("Will call the getReviews API on URL: {}", url);

    /* Return an empty result if something goes wrong to make it possible
       for the composite service to return partial responses
    */
    return getWebClient()
            .get()
            .uri(url)
            .retrieve()
            .bodyToFlux(Review.class).log()
            .onErrorResume(error -> empty());

  }

  @Override
  public void deleteReviews(int productId) {
    streamBridge.send(OUTPUT_REVIEWS, withPayload(new Event<>(DELETE, productId, null)).build());
  }

  private WebClient getWebClient() {
    if (webClient == null) {
      webClient = webClientBuilder.build();
    }
    return webClient;
  }

  private Throwable handleException(Throwable ex) {
    if (!(ex instanceof WebClientResponseException)) {
      log.warn("Got a unexpected error: {}, will rethrow it", ex.toString());
      return ex;
    }

    WebClientResponseException wcre = (WebClientResponseException) ex;

    if (wcre.getStatusCode().isSameCodeAs(HttpStatus.NOT_FOUND)) {
      return new NotFoundException(getErrorMessage(wcre));
    }
    if (wcre.getStatusCode().isSameCodeAs(HttpStatus.UNPROCESSABLE_ENTITY)) {
      return new InvalidInputException(getErrorMessage(wcre));
    }
    log.warn("Got a unexpected HTTP error: {}, will rethrow it", wcre.getStatusCode());
    log.warn("Error body: {}", wcre.getResponseBodyAsString());
    throw wcre;
  }

  private String getErrorMessage(WebClientResponseException ex) {
    try {
      System.out.println(">>>>>>>>>>>>>>>>>>>>>>>:"+ mapper.readValue(ex.getResponseBodyAsString(), HttpErrorInfo.class).message());
      return mapper.readValue(ex.getResponseBodyAsString(), HttpErrorInfo.class).message();
    } catch (IOException ioException) {
      return ex.getMessage();
    }
  }
}
