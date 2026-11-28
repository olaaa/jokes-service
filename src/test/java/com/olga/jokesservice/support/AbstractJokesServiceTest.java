package com.olga.jokesservice.support;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

/*
 * Общая подготовка тестов сервиса. Контекст Spring поднимается как в приложении:
 * настройки из application.yaml, бины из JokesConfiguration. Подменяется только
 * адрес API шуток — на WireMock в Docker. Перед каждым тестом WireMock сбрасывается.
 */
@SpringBootTest
public abstract class AbstractJokesServiceTest {

    protected final JokeApiStubs jokeApiStubs = new JokeApiStubs(JokeApiWireMockContainer.baseUrl());

    @DynamicPropertySource
    static void jokeApiBaseUrl(DynamicPropertyRegistry registry) {
        registry.add("jokes.api.base-url", JokeApiWireMockContainer::baseUrl);
    }

    @BeforeEach
    void resetWiremock() {
        jokeApiStubs.reset();
    }
}
