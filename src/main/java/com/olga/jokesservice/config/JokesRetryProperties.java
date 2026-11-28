package com.olga.jokesservice.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties("jokes.retry")
public record JokesRetryProperties(int maxAttempts, Duration firstPause) {
}
