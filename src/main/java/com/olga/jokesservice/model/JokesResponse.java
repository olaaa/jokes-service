package com.olga.jokesservice.model;

import java.util.List;

public record JokesResponse(int requested, int returned, List<Joke> jokes) {
}
