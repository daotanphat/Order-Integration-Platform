package com.company.oms.integration.imports.application.support;

import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import com.company.oms.platform.security.ApiClientContext;
import com.company.oms.platform.security.ApiClientPrincipal;
import com.company.oms.shared.exception.BusinessException;
import com.company.oms.shared.exception.ErrorCode;

public final class SecurityContextHelper {

    private SecurityContextHelper() {
    }

    public static ApiClientContext requireApiClient() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof ApiClientPrincipal principal) {
            return principal.getDetails();
        }
        throw new BusinessException(ErrorCode.UNAUTHORIZED, HttpStatus.UNAUTHORIZED, "Partner authentication required");
    }
}
