package com.rollingstone.controller;


import java.util.Map;

import com.rollingstone.dto.TokenRequest;
import com.rollingstone.service.TokenBrokerService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Mono;

@RestController
public class OAuthTokenController {

    private final TokenBrokerService tokenBrokerService;

    public OAuthTokenController(TokenBrokerService tokenBrokerService) {
        this.tokenBrokerService = tokenBrokerService;
    }

    @PostMapping(path = "/oauth/token", consumes = "application/json", produces = "application/json")
    public Mono<ResponseEntity<Map<String, Object>>> token(@Valid @RequestBody TokenRequest req) {

        if (!"client_credentials".equals(req.grant_type())) {
            return Mono.just(ResponseEntity.badRequest().body(Map.of(
                    "error", "unsupported_grant_type",
                    "error_description", "Only client_credentials is supported"
            )));
        }

        return tokenBrokerService
                .brokerClientCredentials(req.client_id(), req.client_secret(), req.scope())
                .map(ResponseEntity::ok);
    }
}

