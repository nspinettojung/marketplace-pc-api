package com.marketplace.seller.identity;

import com.marketplace.security.InternalApiKeys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;

@Component
public class HttpIdentityRoleClient implements IdentityRoleClient {

    private final RestClient http;
    private final String internalApiKey;

    public HttpIdentityRoleClient(@Value("${identity.base-url}") String baseUrl,
                                  @Value("${internal.api-key}") String internalApiKey,
                                  @Value("${http.connect-timeout:2s}") Duration connectTimeout,
                                  @Value("${http.read-timeout:5s}") Duration readTimeout) {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(connectTimeout);
        factory.setReadTimeout(readTimeout);
        this.http = RestClient.builder().baseUrl(baseUrl).requestFactory(factory).build();
        this.internalApiKey = internalApiKey;
    }

    @Override
    public void assignRole(String email, String role) {
        http.post()
                .uri("/internal/users/{email}/role", email)
                .header(InternalApiKeys.HEADER, internalApiKey)
                .body(new RoleAssignmentRequest(role))
                .exchange((request, response) -> {
                    int status = response.getStatusCode().value();
                    if (status != 200) {
                        throw new ResponseStatusException(status >= 500
                                ? HttpStatus.BAD_GATEWAY : HttpStatus.valueOf(status),
                                "no se pudo asignar el rol al vendedor");
                    }
                    return null;
                });
    }

    record RoleAssignmentRequest(String role) {
    }
}
