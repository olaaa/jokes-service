package com.olga.jokesservice;

import com.olga.jokesservice.exception.JokesUnavailableException;
import com.olga.jokesservice.model.Joke;
import com.olga.jokesservice.service.JokesService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.stream.IntStream;

import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/*
 * Тесты контроллера: проверка count, коды ответа и тело ответа.
 * Сервис подменён моком, внешний API не участвует.
 * Обработчик ошибок JokesExceptionHandler @WebMvcTest подключает сам.
 */
@WebMvcTest(JokesController.class)
class JokesControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private JokesService jokesService;

    @Test
    void countAbove100_returns400WithMessageFromTask() throws Exception {
        mockMvc.perform(get("/jokes").param("count", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("За один раз можно получить не более 100 шуток"));
        verify(jokesService, never()).fetch(anyInt());
    }

    @Test
    void countZero_returns400() throws Exception {
        mockMvc.perform(get("/jokes").param("count", "0"))
                .andExpect(status().isBadRequest());
        verify(jokesService, never()).fetch(anyInt());
    }

    @Test
    void count100_isAllowed() throws Exception {
        when(jokesService.fetch(100)).thenReturn(jokes(100));

        mockMvc.perform(get("/jokes").param("count", "100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested").value(100))
                .andExpect(jsonPath("$.returned").value(100));
    }

    @Test
    void withoutCount_requestsFiveJokes() throws Exception {
        when(jokesService.fetch(5)).thenReturn(jokes(5));

        mockMvc.perform(get("/jokes"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.returned").value(5));
        verify(jokesService).fetch(5);
    }

    @Test
    void partialResult_returns200WithRequestedAndReturned() throws Exception {
        when(jokesService.fetch(10)).thenReturn(jokes(7));

        mockMvc.perform(get("/jokes").param("count", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.requested").value(10))
                .andExpect(jsonPath("$.returned").value(7))
                .andExpect(jsonPath("$.jokes.length()").value(7))
                .andExpect(jsonPath("$.jokes[0].setup").value("Setup 1"));
    }

    @Test
    void noJokesReceived_returns502() throws Exception {
        when(jokesService.fetch(10)).thenReturn(List.of());

        mockMvc.perform(get("/jokes").param("count", "10"))
                .andExpect(status().isBadGateway());
    }

    @Test
    void jokesUnavailable_returns503ProblemDetail() throws Exception {
        when(jokesService.fetch(5)).thenThrow(
                new JokesUnavailableException("Получение шуток прервано", new InterruptedException()));

        mockMvc.perform(get("/jokes"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.detail").value("Получение шуток прервано"));
    }

    /* Список из jokeCount шуток с номерами от 1 */
    private static List<Joke> jokes(int jokeCount) {
        return IntStream.rangeClosed(1, jokeCount)
                .mapToObj(jokeId -> new Joke(jokeId, "general", "Setup " + jokeId, "Punchline " + jokeId))
                .toList();
    }
}
