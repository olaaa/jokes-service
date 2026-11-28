package com.olga.jokesservice;

import com.olga.jokesservice.model.Joke;
import com.olga.jokesservice.model.JokesResponse;
import com.olga.jokesservice.service.JokesService;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
public class JokesController {
    final JokesService jokesService;

    public JokesController(JokesService jokesService) {
        this.jokesService = jokesService;
    }

    @GetMapping("/jokes")
    public ResponseEntity<JokesResponse> getJokes(@RequestParam(defaultValue = "5") int count) {
        if (count < 1) {
            return badRequest("Количество шуток должно быть не меньше 1");
        }

        if (count > 100) {
            return badRequest("Количество шуток должно быть не больше 100");
        }

        List<Joke> fetchedJokes = jokesService.fetch(count);
        if (fetchedJokes.isEmpty()) {
            return ResponseEntity.of(ProblemDetail.forStatus(HttpStatus.BAD_GATEWAY)).build();
        }
        return ResponseEntity.ok(new JokesResponse(count, fetchedJokes.size(), fetchedJokes));
    }

    private ResponseEntity<JokesResponse> badRequest(String errorMessage) {
        var problemDetail = ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, errorMessage);
        return ResponseEntity.of(problemDetail).build();
    }
}
