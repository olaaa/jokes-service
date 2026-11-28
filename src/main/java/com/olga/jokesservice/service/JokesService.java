package com.olga.jokesservice.service;

import com.olga.jokesservice.config.JokesRetryProperties;
import com.olga.jokesservice.exception.JokesUnavailableException;
import com.olga.jokesservice.model.Joke;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Future;
import java.util.stream.IntStream;

@Service
public class JokesService {
    private final static int BATCH_SIZE = 10;
    final RestClient jokeApiRestClient;
    final JokesRetryProperties retryProperties;
    final ExecutorService jokeExecutor;

    public JokesService(RestClient jokeApiRestClient, JokesRetryProperties retryProperties, ExecutorService jokeExecutor) {
        this.jokeApiRestClient = jokeApiRestClient;
        this.retryProperties = retryProperties;
        this.jokeExecutor = jokeExecutor;
    }

    /**
     * Получает {@code count} шуток пачками по {@value #BATCH_SIZE}: запросы внутри пачки
     * идут параллельно, следующая пачка стартует только после окончания предыдущей.
     *
     * <p>Если вся пачка вернулась пустой, дальше не идём. Пустая пачка значит, что все
     * её запросы упали даже после повторов — внешний API, скорее всего, лежит.
     *
     * <p>Почему так. Худшее время одной шутки при настройках из {@code application.yaml}
     * (таймаут чтения 2 с, 3 попытки, паузы 200 и 400 мс):
     * 2 с + 200 мс + 2 с + 400 мс + 2 с = 6,6 с. Запросы пачки идут параллельно, поэтому
     * и вся пачка — около 6,6 с. Если продолжать после упавшей пачки, для 100 шуток это
     * 10 пачек, то есть до 66 с ожидания, и почти наверняка ради пустого ответа;
     * к тому же упавший сервис получит сотни лишних запросов.
     *
     * @param count сколько шуток нужно, от 1 до 100
     * @return полученные шутки; меньше {@code count}, если часть запросов упала,
     *         и пустой список, если упала уже первая пачка
     */
    public List<Joke> fetch(int count) {
        List<Optional<Joke>> optionals = new ArrayList<>(count);
        for (int startBatchIndex = 0; startBatchIndex < count; startBatchIndex += BATCH_SIZE) {
            // сколько необрботанных осталось
            int batchSize = Math.min(BATCH_SIZE, count - startBatchIndex);
            List<Optional<Joke>> batchResults = executeBatch(batchSize);
            if (batchResults.stream().allMatch(Optional::isEmpty)) {
                break;
            }
            optionals.addAll(batchResults);
        }

        return optionals.stream()
                .filter(Optional::isPresent)
                .map(Optional::get)
                .toList();
    }

    private List<Optional<Joke>> executeBatch(int batchSize) {
        List<Callable<Optional<Joke>>> tasks = IntStream.range(0, batchSize)
                .mapToObj(_ -> {
                    Callable<Optional<Joke>> task = () -> fetchWithRetry();
                    return task;
                })
                .toList();

        List<Optional<Joke>> optionals = new ArrayList<>();
        try {
            List<Future<Optional<Joke>>> futures = jokeExecutor.invokeAll(tasks);
            for (Future<Optional<Joke>> future : futures) {
                try {
                    optionals.add(future.get());
                } catch (ExecutionException e) {
                    optionals.add(Optional.empty());
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new JokesUnavailableException("Получение шуток прервано", e);
        }

        return optionals;
    }

    private Optional<Joke> fetchWithRetry() throws InterruptedException {
        Duration firstPause = retryProperties.firstPause();
        int maxAttempts = retryProperties.maxAttempts();

        Duration pause = firstPause;
        for (int i = 0; i < maxAttempts; i++) {
            try {
                Joke joke = jokeApiRestClient
                        .get()
                        .uri("/random_joke")
                        .retrieve()
                        .body(Joke.class);
                return Optional.ofNullable(joke);
            } catch (RestClientException e) {
                if (maxAttempts == i + 1) {
                    return Optional.empty();
                }

                Thread.sleep(pause);
                pause = pause.multipliedBy(2);
            }
        }

        return Optional.empty();
    }
}
