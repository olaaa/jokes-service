package com.olga.jokesservice.service;

import com.olga.jokesservice.model.Joke;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.util.List;

@Service
public class JokesService {

    @Autowired
    RestClient jokeApiRestClient;

    public List<Joke> fetch(int count) {

    }
}
