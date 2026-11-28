package com.olga.jokesservice.config;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

@EnableConfigurationProperties({JokesRetryProperties.class, JokesApiProperties.class})
@Configuration
public class JokesConfiguration {

    /**
     * Клиент внешнего API шуток с двумя таймаутами.
     *
     * <p>Фабрика запросов — {@link JdkClientHttpRequestFactory}, она отправляет запросы
     * через {@link java.net.http.HttpClient} из JDK:
     * <ul>
     *   <li>клиент встроен в JDK с Java 11 — никаких дополнительных зависимостей;</li>
     *   <li>умеет оба нужных таймаута: соединения — на самом {@code HttpClient},
     *       чтения — на фабрике;</li>
     *   <li>{@code SimpleClientHttpRequestFactory} работает на старом
     *       {@code HttpURLConnection}, и справочник Spring предупреждает, что он может
     *       бросить исключение при чтении кода ошибочного ответа, например 401;</li>
     *   <li>фабрики для Apache HttpClient, Jetty и Reactor Netty требуют отдельной
     *       библиотеки — для этого сервиса лишняя зависимость.</li>
     * </ul>
     * Фабрику выбираем сами: клиент строится вручную через {@code RestClient.builder()},
     * поэтому автоматический выбор фабрики Spring Boot здесь не участвует.
     */
    @Bean
    RestClient jokeApiRestClient(JokesApiProperties apiProperties) {

        /*
         * Таймаут соединения: сколько ждать, пока откроется TCP-соединение с сервером.
         * Срабатывает, когда до запроса дело ещё не дошло: сервер недоступен, адрес
         * не отвечает. По умолчанию у HttpClient этого таймаута нет (Javadoc
         * HttpClient.connectTimeout), и время ожидания определяет операционная
         * система — десятки секунд и больше.
         * Если соединение берётся готовым из прошлого запроса, этот таймаут не действует.
         */
        HttpClient httpClient = HttpClient.newBuilder()
                .connectTimeout(apiProperties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        /*
         * Таймаут чтения: сколько ждать ответ на уже отправленный запрос. Срабатывает,
         * когда соединение есть, а сервер молчит или отдаёт ответ слишком долго.
         * В этой фабрике отсчёт идёт с отправки запроса до конца чтения тела ответа
         * (исходник JdkClientHttpRequest, класс TimeoutHandler), то есть это предел
         * на весь обмен, включая установку соединения, а не на паузу между кусками
         * ответа. Поэтому он должен быть больше таймаута соединения.
         */
        requestFactory.setReadTimeout(apiProperties.readTimeout());

        return RestClient.builder()
                .baseUrl(apiProperties.baseUrl())
                .requestFactory(requestFactory)
                .build();
    }

    @Bean
    ExecutorService jokeExecutor() {
        return Executors.newVirtualThreadPerTaskExecutor();
    }
}
