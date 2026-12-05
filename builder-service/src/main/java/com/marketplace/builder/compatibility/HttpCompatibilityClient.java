package com.marketplace.builder.compatibility;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.util.List;

import com.marketplace.builder.service.InvalidBuildException;

@Component
public class HttpCompatibilityClient implements CompatibilityClient {

    private final RestClient http;

    public HttpCompatibilityClient(@Value("${compatibility.base-url}") String baseUrl) {
        this.http = RestClient.create(baseUrl);
    }

    private record ValidateRequest(String cpuId, String motherboardId, List<RamSelection> rams) {
    }

    @Override
    public ValidationResult validate(String cpuId, String motherboardId, List<RamSelection> rams) {
        try {
            return http.post()
                    .uri("/api/v1/compatibility/validate")
                    .body(new ValidateRequest(cpuId, motherboardId, rams))
                    .exchange((request, response) -> {
                        int status;
                        try {
                            status = response.getStatusCode().value();
                        } catch (Exception exception) {
                            throw new CompatibilityUnavailableException();
                        }
                        if (status == 200) {
                            return response.bodyTo(ValidationResult.class);
                        }
                        if (status == 400 || status == 404) {
                            throw new InvalidBuildException(upstreamMessage(response));
                        }
                        throw new CompatibilityUnavailableException();
                    });
        } catch (RestClientException exception) {
            throw new CompatibilityUnavailableException();
        }
    }

    private String upstreamMessage(org.springframework.http.client.ClientHttpResponse response) {
        try {
            return new String(response.getBody().readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception exception) {
            return "build rechazada por compatibilidad";
        }
    }
}
