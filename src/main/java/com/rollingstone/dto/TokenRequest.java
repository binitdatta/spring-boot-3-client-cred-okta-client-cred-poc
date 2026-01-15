package com.rollingstone.dto;


import jakarta.validation.constraints.NotBlank;

public record TokenRequest(
        @NotBlank String grant_type,
        @NotBlank String client_id,
        @NotBlank String client_secret,
        String scope
) {}
