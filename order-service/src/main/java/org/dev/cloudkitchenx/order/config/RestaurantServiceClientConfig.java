package org.dev.cloudkitchenx.order.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;

@Configuration
public class RestaurantServiceClientConfig {

    @Bean
    public HttpClient restaurantServiceHttpClient() {
        return HttpClient.newHttpClient();
    }
}

