package com.siriusxi.cloud.infra.auth.server.config.user;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.crypto.factory.PasswordEncoderFactories;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.provisioning.InMemoryUserDetailsManager;
import org.springframework.security.web.DefaultRedirectStrategy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.SavedRequestAwareAuthenticationSuccessHandler;

import java.net.URI;

/** Configures application security and end users recognized by this Authorization Server. */
@Configuration
class UserConfig {

  @Bean
  SecurityFilterChain defaultSecurityFilterChain(HttpSecurity http) throws Exception {
    return http.authorizeHttpRequests(
            authorize ->
                authorize
                    .requestMatchers("/actuator/**", "/.well-known/jwks.json")
                    .permitAll()
                    .anyRequest()
                    .authenticated())
        .formLogin(form -> form.successHandler(loginSuccessHandler()))
        .httpBasic(Customizer.withDefaults())
        .build();
  }

  private SavedRequestAwareAuthenticationSuccessHandler loginSuccessHandler() {
    var handler = new SavedRequestAwareAuthenticationSuccessHandler();
    handler.setRedirectStrategy(new DefaultRedirectStrategy() {
      @Override
      protected String calculateRedirectUrl(String contextPath, String url) {
        if (url.startsWith("http://") || url.startsWith("https://")) {
          // The saved request was built behind the gateway; stay on the browser's origin.
          URI savedRequest = URI.create(url);
          String path = savedRequest.getRawPath();
          if (!path.startsWith("/") || path.startsWith("//")) {
            return contextPath + "/";
          }
          String query = savedRequest.getRawQuery();
          return path + (query == null ? "" : "?" + query);
        }
        return super.calculateRedirectUrl(contextPath, url);
      }
    });
    return handler;
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return PasswordEncoderFactories.createDelegatingPasswordEncoder();
  }

  @Bean
  UserDetailsService userDetailsService(PasswordEncoder passwordEncoder) {
    return new InMemoryUserDetailsManager(
        User.builder()
            .username("taman")
            .password(passwordEncoder.encode("password"))
            .roles("USER")
            .build());
  }
}
