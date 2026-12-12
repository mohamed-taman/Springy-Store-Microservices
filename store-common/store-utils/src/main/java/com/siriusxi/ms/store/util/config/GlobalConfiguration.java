package com.siriusxi.ms.store.util.config;

import com.fasterxml.jackson.annotation.JsonAutoDetect;
import org.springframework.boot.jackson.autoconfigure.JsonMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.cfg.EnumFeature;

/**
 * Class <code>GlobalConfiguration</code> holds all configurations that used by all the system
 * services.
 *
 * @author mohamed.taman
 * @version v4.6
 * @since v0.1
 */
@Configuration
public class GlobalConfiguration {

  /**
   * Preserves private field visibility and enum names in shared DTOs.
   *
   * @return JsonMapperBuilderCustomizer builder
   */
  @Bean
  public JsonMapperBuilderCustomizer jacksonCustomizer() {
    return builder -> builder
        .changeDefaultVisibility(
            visibility -> visibility.withFieldVisibility(JsonAutoDetect.Visibility.ANY))
        .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING, EnumFeature.READ_ENUMS_USING_TO_STRING);
  }
}
