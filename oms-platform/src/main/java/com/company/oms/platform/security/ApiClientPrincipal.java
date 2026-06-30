package com.company.oms.platform.security;

import java.util.Collection;
import java.util.UUID;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;

public class ApiClientPrincipal implements Authentication {

    private final ApiClientContext context;
    private boolean authenticated = true;

    public ApiClientPrincipal(ApiClientContext context) {
        this.context = context;
    }

    @Override
    public Collection<? extends GrantedAuthority> getAuthorities() {
        return context.scopes().stream()
                .map(scope -> (GrantedAuthority) () -> scope)
                .toList();
    }

    @Override
    public Object getCredentials() {
        return null;
    }

    @Override
    public ApiClientContext getDetails() {
        return context;
    }

    public UUID getClientId() {
        return context.id();
    }

    @Override
    public Object getPrincipal() {
        return context.clientName();
    }

    @Override
    public boolean isAuthenticated() {
        return authenticated;
    }

    @Override
    public void setAuthenticated(boolean isAuthenticated) throws IllegalArgumentException {
        this.authenticated = isAuthenticated;
    }

    @Override
    public String getName() {
        return context.clientName();
    }
}
