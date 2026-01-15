package com.rollingstone.service;

import java.time.Duration;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.reactive.function.client.WebClient;

import reactor.core.publisher.Mono;

@Service
public class TokenBrokerService {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final WebClient webClient;

    private final String oktaTokenUrl;
    private final String keycloakTokenUrl;

    public TokenBrokerService(
            WebClient webClient,
            @Value("${broker.okta.issuerBaseUrl}") String oktaBase,
            @Value("${broker.okta.authServerId}") String oktaAsId,
            @Value("${broker.keycloak.baseUrl}") String kcBase,
            @Value("${broker.keycloak.realm}") String kcRealm
    ) {
        this.webClient = webClient;

        // Defensive normalization to avoid accidental double slashes
        String oktaBaseNorm = trimTrailingSlash(oktaBase);
        String kcBaseNorm = trimTrailingSlash(kcBase);

        this.oktaTokenUrl = oktaBaseNorm + "/oauth2/" + oktaAsId + "/v1/token";
        this.keycloakTokenUrl = kcBaseNorm + "/realms/" + kcRealm + "/protocol/openid-connect/token";
    }

    public Mono<Map<String, Object>> brokerClientCredentials(String clientId, String clientSecret, String scope) {
        return callOktaToken(clientId, clientSecret, scope)
                .flatMap(oktaToken -> {
                    Object oktaAccessToken = oktaToken.get("access_token");
                    if (oktaAccessToken == null) {
                        return Mono.error(new IllegalStateException("Okta token response missing access_token"));
                    }
                    return callKeycloakToken(clientId, clientSecret, scope);
                });
    }

    private Mono<Map<String, Object>> callOktaToken(String clientId, String clientSecret, String scope) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");

        // Using client_secret_post; switch to Basic Auth if your Okta app is configured for client_secret_basic.
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        if (scope != null && !scope.isBlank()) {
            form.add("scope", scope);
        }

        return webClient.post()
                .uri(oktaTokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(form)
                .retrieve()
                .onStatus(HttpStatusCode::isError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException(
                                        "Okta /token failed: HTTP " + resp.statusCode() + " body=" + body
                                )))
                )
                .bodyToMono(MAP_TYPE)
                .timeout(Duration.ofSeconds(15));
    }

    private Mono<Map<String, Object>> callKeycloakToken(String clientId, String clientSecret, String scope) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        if (scope != null && !scope.isBlank()) {
            form.add("scope", scope);
        }

        return webClient.post()
                .uri(keycloakTokenUrl)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(form)
                .retrieve()
                .onStatus(HttpStatusCode::isError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException(
                                        "Keycloak /token failed: HTTP " + resp.statusCode() + " body=" + body
                                )))
                )
                .bodyToMono(MAP_TYPE)
                .timeout(Duration.ofSeconds(15));
    }

    private static String trimTrailingSlash(String s) {
        if (s == null) return null;
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
