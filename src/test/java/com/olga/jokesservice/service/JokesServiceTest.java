package com.olga.jokesservice.service;

import com.olga.jokesservice.config.JokesRetryProperties;
import com.olga.jokesservice.model.Joke;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.http.HttpClient;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntPredicate;

import static org.assertj.core.api.Assertions.assertThat;

/*
 * Тесты сервиса на настоящем HTTP: поддельный API шуток — HttpServer из JDK
 * на свободном порту. Он считает запросы и одновременные запросы, умеет
 * задерживать ответ и отвечать 503 на выбранные по номеру запросы.
 */
class JokesServiceTest {

    private static final Duration SHORT_PAUSE = Duration.ofMillis(10);

    private FakeJokeApi fakeJokeApi;
    private ExecutorService jokeExecutor;

    @BeforeEach
    void startFakeApi() throws IOException {
        fakeJokeApi = new FakeJokeApi();
        jokeExecutor = Executors.newVirtualThreadPerTaskExecutor();
    }

    @AfterEach
    void stopFakeApi() {
        jokeExecutor.close();
        fakeJokeApi.stop();
    }

    @Test
    void count25_makes25RequestsAndReturns25Jokes() {
        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 3).fetch(25);

        assertThat(receivedJokes).hasSize(25);
        assertThat(fakeJokeApi.requestCount()).isEqualTo(25);
    }

    @Test
    void neverMoreThan10RequestsAtOnce() {
        fakeJokeApi.responseDelay = Duration.ofMillis(100);

        service(Duration.ofSeconds(2), 3).fetch(25);

        assertThat(fakeJokeApi.maxConcurrentRequests()).isLessThanOrEqualTo(10);
        /* Больше одного одновременно — значит, запросы действительно идут параллельно */
        assertThat(fakeJokeApi.maxConcurrentRequests()).isGreaterThan(1);
    }

    @Test
    void batchesRunOneAfterAnother() {
        fakeJokeApi.responseDelay = Duration.ofMillis(200);

        long startNanos = System.nanoTime();
        service(Duration.ofSeconds(2), 3).fetch(25);
        Duration elapsed = Duration.ofNanos(System.nanoTime() - startNanos);

        /* 25 шуток — три пачки подряд, каждая не быстрее одной задержки ответа */
        assertThat(elapsed).isGreaterThanOrEqualTo(Duration.ofMillis(600));
    }

    @Test
    void failedRequestIsRetried() {
        fakeJokeApi.failingRequests = requestNumber -> requestNumber == 1;

        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 3).fetch(1);

        assertThat(receivedJokes).hasSize(1);
        assertThat(fakeJokeApi.requestCount()).isEqualTo(2);
    }

    @Test
    void allAttemptsFailed_jokeIsMissing() {
        fakeJokeApi.failingRequests = requestNumber -> true;

        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 3).fetch(1);

        assertThat(receivedJokes).isEmpty();
        assertThat(fakeJokeApi.requestCount()).isEqualTo(3);
    }

    @Test
    void partialResult_returnsJokesThatWereReceived() {
        /* Одна попытка на шутку: первые два запроса падают, остальные восемь проходят */
        fakeJokeApi.failingRequests = requestNumber -> requestNumber <= 2;

        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 1).fetch(10);

        assertThat(receivedJokes).hasSize(8);
    }

    @Test
    void fullyFailedBatch_stopsFetching() {
        fakeJokeApi.failingRequests = requestNumber -> true;

        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 2).fetch(25);

        assertThat(receivedJokes).isEmpty();
        /* Только первая пачка: 10 шуток по 2 попытки, следующие пачки не запускаются */
        assertThat(fakeJokeApi.requestCount()).isEqualTo(20);
    }

    @Test
    void slowResponse_isCutByReadTimeoutAndRetried() {
        fakeJokeApi.responseDelay = Duration.ofSeconds(1);

        List<Joke> receivedJokes = service(Duration.ofMillis(300), 2).fetch(1);

        assertThat(receivedJokes).isEmpty();
        assertThat(fakeJokeApi.requestCount()).isEqualTo(2);
    }

    @Test
    void jokeFieldsAreReadFromJson() {
        List<Joke> receivedJokes = service(Duration.ofSeconds(2), 3).fetch(1);

        assertThat(receivedJokes).containsExactly(new Joke(1, "general", "Setup 1", "Punchline 1"));
    }

    /* Сервис с клиентом на поддельный API; таймауты устроены как в JokesConfiguration */
    private JokesService service(Duration readTimeout, int maxAttempts) {
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(1))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        RestClient jokeApiRestClient = RestClient.builder()
                .baseUrl(fakeJokeApi.baseUrl())
                .requestFactory(requestFactory)
                .build();
        return new JokesService(jokeApiRestClient, new JokesRetryProperties(maxAttempts, SHORT_PAUSE), jokeExecutor);
    }

    /* Поддельный API шуток: отвечает на /random_joke в формате API из условия */
    private static final class FakeJokeApi {

        private final HttpServer httpServer;
        private final AtomicInteger requestCounter = new AtomicInteger();
        private final AtomicInteger concurrentRequests = new AtomicInteger();
        private final AtomicInteger maxConcurrentRequests = new AtomicInteger();

        volatile Duration responseDelay = Duration.ZERO;
        volatile IntPredicate failingRequests = requestNumber -> false;

        FakeJokeApi() throws IOException {
            httpServer = HttpServer.create(new InetSocketAddress("localhost", 0), 0);
            httpServer.createContext("/random_joke", this::handle);
            /* Без своего executor HttpServer обрабатывает запросы по одному */
            httpServer.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
            httpServer.start();
        }

        private void handle(HttpExchange exchange) throws IOException {
            int requestNumber = requestCounter.incrementAndGet();
            int requestsNow = concurrentRequests.incrementAndGet();
            maxConcurrentRequests.accumulateAndGet(requestsNow, Math::max);
            try {
                Thread.sleep(responseDelay);
            } catch (InterruptedException interruption) {
                Thread.currentThread().interrupt();
            } finally {
                /* Уменьшаем до отправки ответа, иначе следующая пачка застанет устаревший счётчик */
                concurrentRequests.decrementAndGet();
            }
            if (failingRequests.test(requestNumber)) {
                send(exchange, 503, "text/html", "<html><body>503 Server Error</body></html>");
            } else {
                String jokeJson = """
                        {"type":"general","setup":"Setup %d","punchline":"Punchline %d","id":%d}"""
                        .formatted(requestNumber, requestNumber, requestNumber);
                send(exchange, 200, "application/json", jokeJson);
            }
        }

        private static void send(HttpExchange exchange, int statusCode, String contentType, String body) throws IOException {
            byte[] bodyBytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", contentType);
            exchange.sendResponseHeaders(statusCode, bodyBytes.length);
            try (OutputStream responseBody = exchange.getResponseBody()) {
                responseBody.write(bodyBytes);
            }
        }

        String baseUrl() {
            return "http://localhost:" + httpServer.getAddress().getPort();
        }

        int requestCount() {
            return requestCounter.get();
        }

        int maxConcurrentRequests() {
            return maxConcurrentRequests.get();
        }

        void stop() {
            httpServer.stop(0);
        }
    }
}
