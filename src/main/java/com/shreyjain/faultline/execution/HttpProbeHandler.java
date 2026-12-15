package com.shreyjain.faultline.execution;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;

@Component
public class HttpProbeHandler
        implements ExecutionEngine.TaskHandler {

    private final ObjectMapper mapper;
    private final URI target;
    private final HttpClient client;

    public HttpProbeHandler(
            ObjectMapper mapper,
            @Value("${faultline.probe.url:http://host.docker.internal:8001/openapi.json}")
            String target) {

        this.mapper = mapper;
        this.target = URI.create(target);

        this.client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(3))
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Override
    public String type() {
        return "HTTP_PROBE";
    }

    @Override
    public String execute(String payload) throws Exception {

        long start = System.nanoTime();

        HttpRequest request = HttpRequest.newBuilder(target)
                .timeout(Duration.ofSeconds(10))
                .GET()
                .build();

        HttpResponse<Void> response = client.send(
                request,
                HttpResponse.BodyHandlers.discarding());

        long latency = (System.nanoTime() - start) / 1_000_000;

        if (response.statusCode() < 200
                || response.statusCode() >= 300) {
            throw new IllegalStateException(
                    "HTTP probe failed: " + response.statusCode());
        }

        return mapper.createObjectNode()
                .put("target", target.toString())
                .put("statusCode", response.statusCode())
                .put("latencyMs", latency)
                .put("healthy", true)
                .toString();
    }
}
