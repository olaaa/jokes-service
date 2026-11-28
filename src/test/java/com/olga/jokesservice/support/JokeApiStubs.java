package com.olga.jokesservice.support;

import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Map;

/*
 * Заглушки API шуток в WireMock и счётчик запросов.
 * Всё через служебный API WireMock: /__admin/mappings, /__admin/requests/count.
 */
public final class JokeApiStubs {

    public static final String JOKE_JSON = """
            {"type": "general", "setup": "What did the fish say when it hit the wall?", "punchline": "Dam.", "id": 1}""";

    private final RestClient wiremockAdmin;

    public JokeApiStubs(String wiremockBaseUrl) {
        this.wiremockAdmin = RestClient.builder()
                .baseUrl(wiremockBaseUrl + "/__admin")
                .build();
    }

    /* Убирает все заглушки и очищает журнал запросов */
    public void reset() {
        wiremockAdmin.post().uri("/reset").retrieve().toBodilessEntity();
    }

    public void joke() {
        jokeWithDelay(Duration.ZERO);
    }

    public void jokeWithDelay(Duration responseDelay) {
        add("""
                {"request": {"method": "GET", "urlPath": "/random_joke"},
                 "response": {"status": 200, "fixedDelayMilliseconds": %d,
                              "headers": {"Content-Type": "application/json"}, "body": %s}}"""
                .formatted(responseDelay.toMillis(), quoted(JOKE_JSON)));
    }

    public void serviceUnavailable() {
        add("""
                {"request": {"method": "GET", "urlPath": "/random_joke"},
                 "response": {"status": 503, "body": "<html><body>503 Server Error</body></html>"}}""");
    }

    /* Сценарий WireMock: первый запрос — 503, следующие — шутка */
    public void firstUnavailableThenJoke() {
        add("""
                {"scenarioName": "retry", "requiredScenarioState": "Started", "newScenarioState": "recovered",
                 "request": {"method": "GET", "urlPath": "/random_joke"},
                 "response": {"status": 503}}""");
        add("""
                {"scenarioName": "retry", "requiredScenarioState": "recovered",
                 "request": {"method": "GET", "urlPath": "/random_joke"},
                 "response": {"status": 200, "headers": {"Content-Type": "application/json"}, "body": %s}}"""
                .formatted(quoted(JOKE_JSON)));
    }

    /* Сколько запросов на /random_joke получил WireMock с последнего сброса */
    public int requestCount() {
        Map<?, ?> countResponse = wiremockAdmin.post()
                .uri("/requests/count")
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"method": "GET", "urlPath": "/random_joke"}""")
                .retrieve()
                .body(Map.class);
        return ((Number) countResponse.get("count")).intValue();
    }

    private void add(String mappingJson) {
        wiremockAdmin.post()
                .uri("/mappings")
                .contentType(MediaType.APPLICATION_JSON)
                .body(mappingJson)
                .retrieve()
                .toBodilessEntity();
    }

    /* Тело ответа в заглушке передаётся JSON-строкой */
    private static String quoted(String json) {
        return "\"" + json.replace("\"", "\\\"") + "\"";
    }
}
