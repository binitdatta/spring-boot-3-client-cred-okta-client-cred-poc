package com.rollingstone.controller;

import java.util.Map;

import com.rollingstone.service.TokenBrokerDifferentService;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

import com.rollingstone.service.TokenBrokerService;

import reactor.core.publisher.Mono;

@Controller
public class TokenUiController {

    private final TokenBrokerDifferentService tokenBrokerService;

    public TokenUiController(TokenBrokerDifferentService tokenBrokerService) {
        this.tokenBrokerService = tokenBrokerService;
    }

    @GetMapping("/ui/token")
    public String page(Model model) {
        model.addAttribute("scope", "kc.bridge");
        model.addAttribute("resultJson", "");
        model.addAttribute("error", "");
        return "token";
    }

    @PostMapping("/ui/token")
    public Mono<String> submit(@RequestParam(name = "scope", required = false) String scope, Model model) {
        String effectiveScope = (scope == null || scope.isBlank()) ? "kc.bridge" : scope.trim();

        return tokenBrokerService.brokerClientCredentials(effectiveScope)
                .map(tokenMap -> {
                    model.addAttribute("scope", effectiveScope);
                    model.addAttribute("resultJson", prettyJson(tokenMap));
                    model.addAttribute("error", "");
                    return "token";
                })
                .onErrorResume(ex -> {
                    model.addAttribute("scope", effectiveScope);
                    model.addAttribute("resultJson", "");
                    model.addAttribute("error", rootMessage(ex));
                    return Mono.just("token");
                });
    }

    private static String prettyJson(Map<String, Object> map) {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n");
        int i = 0;
        for (Map.Entry<String, Object> e : map.entrySet()) {
            sb.append("  \"").append(e.getKey()).append("\": ");
            Object v = e.getValue();
            if (v == null) sb.append("null");
            else if (v instanceof Number || v instanceof Boolean) sb.append(v);
            else sb.append("\"").append(String.valueOf(v).replace("\"", "\\\"")).append("\"");
            if (++i < map.size()) sb.append(",");
            sb.append("\n");
        }
        sb.append("}");
        return sb.toString();
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null) cur = cur.getCause();
        return (cur.getMessage() != null) ? cur.getMessage() : cur.toString();
    }
}
