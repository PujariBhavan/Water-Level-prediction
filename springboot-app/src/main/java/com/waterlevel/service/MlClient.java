package com.waterlevel.service;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Thin HTTP client for the Python ML microservice (Flask, port 5001 by default). */
@Service
public class MlClient {
    private final RestTemplate rest = new RestTemplate();

    @Value("${ml.service.url}")
    private String baseUrl;

    public JsonNode metrics() {
        return rest.getForObject(baseUrl + "/metrics", JsonNode.class);
    }

    public JsonNode backtest() {
        return rest.getForObject(baseUrl + "/backtest", JsonNode.class);
    }

    public JsonNode predict(String model, List<Map<String, Object>> history) {
        Map<String, Object> body = new HashMap<>();
        body.put("model", model);
        body.put("history", history);
        return rest.postForObject(baseUrl + "/predict", body, JsonNode.class);
    }
}
