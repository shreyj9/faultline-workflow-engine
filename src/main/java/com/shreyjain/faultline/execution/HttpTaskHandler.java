package com.shreyjain.faultline.execution;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.Set;

@Component
public class HttpTaskHandler implements ExecutionEngine.TaskHandler {

    private final ObjectMapper mapper;
    private final String baseUrl;
    private final HttpClient client;

    public HttpTaskHandler(
            ObjectMapper mapper,
            @Value("${faultline.integration.url:http://host.docker.internal:8091}")
            String baseUrl) {

        this.mapper = mapper;
        this.baseUrl = baseUrl;

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String type() {
        return "HTTP_TASK";
    }

    @Override
    public String execute(String payload) throws Exception {

        JsonNode input = mapper.readTree(payload);

        String operation = input.path("operation").asText();
        String runId = input.path("run_id").asText();

        if (!Set.of("inspect", "validate", "report")
                .contains(operation)) {
            throw new IllegalArgumentException(
                    "Unsupported operation");
        }

        if (!runId.matches("[a-zA-Z0-9_-]{1,64}")) {
            throw new IllegalArgumentException(
                    "Invalid run identifier");
        }

        String body = mapper.createObjectNode()
                .put("run_id", runId)
                .toString();

        HttpRequest request = HttpRequest.newBuilder(
                        URI.create(baseUrl + "/" + operation))
                .timeout(Duration.ofSeconds(10))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();

        HttpResponse<String> response = client.send(
                request,
                HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() < 200 ||
                response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "Processing service returned HTTP "
                    + response.statusCode());
        }

        return mapper.readTree(response.body()).toString();
    }
}
