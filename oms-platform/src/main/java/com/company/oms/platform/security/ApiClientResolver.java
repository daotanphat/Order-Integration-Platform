package com.company.oms.platform.security;

import java.util.Optional;

public interface ApiClientResolver {

    Optional<ApiClientContext> resolveByApiKeyHash(String apiKeyHash);
}
