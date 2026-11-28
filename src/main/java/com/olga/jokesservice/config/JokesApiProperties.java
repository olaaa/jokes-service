package com.olga.jokesservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("jokes.api")
public record JokesApiProperties(String baseUrl, Duration connectTimeout, Duration readTimeout) {

}

