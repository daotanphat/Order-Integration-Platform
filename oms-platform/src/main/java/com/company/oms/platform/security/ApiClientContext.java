package com.company.oms.platform.security;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

public record ApiClientContext(
        UUID id,
        String clientName,
        Set<String> scopes
) {

    public boolean hasScope(String scope) {
        return scopes.contains(scope);
    }

    public boolean hasAnyScope(String... required) {
        for (String scope : required) {
            if (scopes.contains(scope)) {
                return true;
            }
        }
        return false;
    }

    public static ApiClientContext from(UUID id, String clientName, List<String> scopes) {
        return new ApiClientContext(id, clientName, scopes.stream().collect(Collectors.toUnmodifiableSet()));
    }
}
