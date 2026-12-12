package com.siriusxi.ms.store.ps.infra;

import com.siriusxi.ms.store.api.core.product.ProductService;
import com.siriusxi.ms.store.api.core.product.dto.Product;
import com.siriusxi.ms.store.api.event.Event;
import com.siriusxi.ms.store.util.exceptions.EventProcessingException;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.function.Consumer;

@Configuration(proxyBeanMethods = false)
public class MessageProcessor {

    private static final Logger log = LogManager.getLogger(MessageProcessor.class);

    private final ProductService productService;

    @Autowired
    public MessageProcessor(@Qualifier("ProductServiceImpl") ProductService productService) {
        this.productService = productService;
    }

    @Bean
    public Consumer<Event<Integer, Product>> processEvent() {
        return this::process;
    }

    public void process(Event<Integer, Product> event) {

        log.info("Process message created at {}...", event.getEventCreatedAt());

        switch (event.getEventType()) {
            case CREATE: {
                Product product = event.getData();
                log.info("Create product with ID: {}", product.getProductId());
                productService.createProduct(product);
                break;
            }
            case DELETE: {
                log.info("Delete product with Product Id: {}", event.getKey());
                productService.deleteProduct(event.getKey());
                break;
            }
            default: {
                String errorMessage =
                        "Incorrect event type: "
                                .concat(event.getEventType().toString())
                                .concat(", expected a CREATE or DELETE event.");
                log.warn(errorMessage);
                throw new EventProcessingException(errorMessage);
            }
        }

        log.info("Message processing done!");
    }

}
