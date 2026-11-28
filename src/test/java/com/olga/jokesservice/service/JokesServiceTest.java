package com.olga.jokesservice.service;

import com.olga.jokesservice.model.Joke;
import com.olga.jokesservice.support.AbstractJokesServiceTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/*
 * Тесты сервиса на настоящем HTTP: API шуток подменяет WireMock в Docker.
 * Сервис — бин из контекста Spring с настройками из application.yaml.
 * Подготовка — в AbstractJokesServiceTest, заглушки — в JokeApiStubs.
 */
class JokesServiceTest extends AbstractJokesServiceTest {

    @Autowired
    private JokesService jokesService;

    @Test
    void count25_makes25RequestsAndReturns25Jokes() {
        jokeApiStubs.joke();

        List<Joke> receivedJokes = jokesService.fetch(25);

        assertThat(receivedJokes).hasSize(25);
        assertThat(jokeApiStubs.requestCount()).isEqualTo(25);
    }

    @Test
    void batchesRunOneAfterAnother() {
        jokeApiStubs.jokeWithDelay(Duration.ofMillis(200));

        long startNanos = System.nanoTime();
        jokesService.fetch(25);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startNanos);

        /* 25 шуток — три пачки подряд, каждая не быстрее одной задержки ответа */
        assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(600));
    }

    @Test
    void failedRequestIsRetried() {
        jokeApiStubs.firstUnavailableThenJoke();

        List<Joke> receivedJokes = jokesService.fetch(1);

        assertThat(receivedJokes).hasSize(1);
        assertThat(jokeApiStubs.requestCount()).isEqualTo(2);
    }

    @Test
    void allAttemptsFailed_jokeIsMissing() {
        jokeApiStubs.serviceUnavailable();

        List<Joke> receivedJokes = jokesService.fetch(1);

        assertThat(receivedJokes).isEmpty();
        assertThat(jokeApiStubs.requestCount()).isEqualTo(3);
    }

    @Test
    void fullyFailedBatch_stopsFetching() {
        jokeApiStubs.serviceUnavailable();

        List<Joke> receivedJokes = jokesService.fetch(25);

        assertThat(receivedJokes).isEmpty();
        /* Только первая пачка: 10 шуток по 3 попытки, следующие пачки не запускаются */
        assertThat(jokeApiStubs.requestCount()).isEqualTo(30);
    }

    @Test
    void slowResponse_isCutByReadTimeoutAndRetried() {
        /* Ответ через 3 с при таймауте чтения 2 с: каждая из 3 попыток обрывается, тест идёт около 6,6 с */
        jokeApiStubs.jokeWithDelay(Duration.ofSeconds(3));

        long startNanos = System.nanoTime();
        List<Joke> receivedJokes = jokesService.fetch(1);
        Duration duration = Duration.ofNanos(System.nanoTime() - startNanos);
        assertThat(receivedJokes).isEmpty();
        assertThat(jokeApiStubs.requestCount()).isEqualTo(3);
        System.out.println(duration);
        assertThat(duration).isGreaterThanOrEqualTo(Duration.ofMillis(6600));
    }

    @Test
    void jokeFieldsAreReadFromJson() {
        jokeApiStubs.joke();

        List<Joke> receivedJokes = jokesService.fetch(1);

        assertThat(receivedJokes).containsExactly(
                new Joke(1, "general", "What did the fish say when it hit the wall?", "Dam."));
    }
}
