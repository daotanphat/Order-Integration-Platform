package com.company.oms.platform.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Optional;

import org.springframework.stereotype.Service;

@Service
public class ApiClientResolverAdapter implements ApiClientResolver {

    private final ApiClientJpaRepository repository;

    public ApiClientResolverAdapter(ApiClientJpaRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<ApiClientContext> resolveByApiKeyHash(String apiKeyHash) {
        return repository.findByApiKeyHashAndActiveTrue(apiKeyHash)
                .map(entity -> ApiClientContext.from(entity.getId(), entity.getClientName(), entity.getScopes()));
    }

    public static String hashApiKey(String rawApiKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(rawApiKey.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 not available", ex);
        }
    }
}
