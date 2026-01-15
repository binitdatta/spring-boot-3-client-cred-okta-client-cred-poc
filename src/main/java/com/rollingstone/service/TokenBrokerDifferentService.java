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
public class TokenBrokerDifferentService {

    private static final ParameterizedTypeReference<Map<String, Object>> MAP_TYPE =
            new ParameterizedTypeReference<>() {};

    private final WebClient webClient;

    private final String oktaTokenUrl;
    private final String keycloakTokenUrl;

    private final String oktaClientId;
    private final String oktaClientSecret;

    private final String keycloakClientId;
    private final String keycloakClientSecret;

    private final Duration timeout;

    public TokenBrokerDifferentService(
            WebClient webClient,
            @Value("${broker.okta.issuerBaseUrl}") String oktaBase,
            @Value("${broker.okta.authServerId}") String oktaAsId,
            @Value("${broker.okta.clientId}") String oktaClientId,
            @Value("${broker.okta.clientSecret}") String oktaClientSecret,
            @Value("${broker.keycloak.baseUrl}") String kcBase,
            @Value("${broker.keycloak.realm}") String kcRealm,
            @Value("${broker.keycloak.clientId}") String keycloakClientId,
            @Value("${broker.keycloak.clientSecret}") String keycloakClientSecret,
            @Value("${broker.http.timeoutSeconds:15}") long timeoutSeconds
    ) {
        this.webClient = webClient;

        this.oktaTokenUrl = trimTrailingSlash(oktaBase) + "/oauth2/" + oktaAsId + "/v1/token";
        this.keycloakTokenUrl = trimTrailingSlash(kcBase) + "/realms/" + kcRealm + "/protocol/openid-connect/token";

        this.oktaClientId = oktaClientId;
        this.oktaClientSecret = oktaClientSecret;

        this.keycloakClientId = keycloakClientId;
        this.keycloakClientSecret = keycloakClientSecret;

        this.timeout = Duration.ofSeconds(timeoutSeconds);
    }

    /**
     * Broker flow:
     * 1) Okta /token (client_credentials, scope=kc.bridge) -> ensures caller is authorized (conceptually)
     * 2) Keycloak /token (client_credentials, no scope forwarded) -> returns Keycloak access token
     */
    public Mono<Map<String, Object>> brokerClientCredentials(String scope) {
        String effectiveScope = (scope == null || scope.isBlank()) ? "kc.bridge" : scope.trim();

        return callOktaToken(oktaClientId, oktaClientSecret, effectiveScope)
                .flatMap(oktaToken -> {
                    Object accessToken = oktaToken.get("access_token");
                    if (accessToken == null) {
                        return Mono.error(new IllegalStateException("Okta token response missing access_token"));
                    }
                    // Do NOT forward Okta scope to Keycloak unless you create a matching Keycloak client scope.
                    return callKeycloakToken(keycloakClientId, keycloakClientSecret);
                });
    }

    private Mono<Map<String, Object>> callOktaToken(String clientId, String clientSecret, String scope) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");

        // client_secret_post; if your Okta app is set to client_secret_basic, switch accordingly.
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        if (scope != null && !scope.isBlank()) {
            form.add("scope", scope);
        }

        return postForm(oktaTokenUrl, form, "Okta");
    }

    private Mono<Map<String, Object>> callKeycloakToken(String clientId, String clientSecret) {
        MultiValueMap<String, String> form = new LinkedMultiValueMap<>();
        form.add("grant_type", "client_credentials");
        form.add("client_id", clientId);
        form.add("client_secret", clientSecret);

        return postForm(keycloakTokenUrl, form, "Keycloak");
    }

    private Mono<Map<String, Object>> postForm(String url, MultiValueMap<String, String> form, String systemName) {
        return webClient.post()
                .uri(url)
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .accept(MediaType.APPLICATION_JSON)
                .bodyValue(form)
                .retrieve()
                .onStatus(HttpStatusCode::isError, resp ->
                        resp.bodyToMono(String.class)
                                .defaultIfEmpty("")
                                .flatMap(body -> Mono.error(new RuntimeException(
                                        systemName + " /token failed: HTTP " + resp.statusCode() + " body=" + body
                                )))
                )
                .bodyToMono(MAP_TYPE)
                .timeout(timeout);
    }

    private static String trimTrailingSlash(String s) {
        if (s == null) return null;
        return s.endsWith("/") ? s.substring(0, s.length() - 1) : s;
    }
}
