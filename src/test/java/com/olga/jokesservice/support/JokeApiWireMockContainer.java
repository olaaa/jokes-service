package com.olga.jokesservice.support;

import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.utility.DockerImageName;

/*
 * WireMock в Docker вместо API шуток. Один контейнер на все тестовые классы:
 * запускается при первом обращении, останавливает его Testcontainers
 * по окончании тестов. Нужен запущенный Docker.
 */
public final class JokeApiWireMockContainer {

    private static final int WIREMOCK_PORT = 8080;

    private static final GenericContainer<?> CONTAINER =
            new GenericContainer<>(DockerImageName.parse("wiremock/wiremock:3.13.2"))
                    .withExposedPorts(WIREMOCK_PORT)
                    .waitingFor(Wait.forHttp("/__admin/mappings").forStatusCode(200));

    static {
        CONTAINER.start();
    }

    private JokeApiWireMockContainer() {
    }

    /* Адрес WireMock на машине, где идут тесты: порт контейнера проброшен на случайный */
    public static String baseUrl() {
        return "http://" + CONTAINER.getHost() + ":" + CONTAINER.getMappedPort(WIREMOCK_PORT);
    }
}
