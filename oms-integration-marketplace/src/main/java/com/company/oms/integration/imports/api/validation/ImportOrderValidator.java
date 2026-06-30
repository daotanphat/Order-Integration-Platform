package com.company.oms.integration.imports.api.validation;

import com.company.oms.integration.imports.api.dto.ImportOrderRequestDto;
import com.company.oms.shared.domain.Channel;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class ImportOrderValidator implements ConstraintValidator<ValidImportOrder, ImportOrderRequestDto> {

    @Override
    public boolean isValid(ImportOrderRequestDto value, ConstraintValidatorContext context) {
        if (value == null) {
            return true;
        }
        boolean valid = true;
        context.disableDefaultConstraintViolation();

        if (value.channel() != Channel.WEBSITE
                && (value.marketplaceAccountId() == null || value.marketplaceAccountId().isBlank())) {
            context.buildConstraintViolationWithTemplate("marketplaceAccountId is required for marketplace channels")
                    .addPropertyNode("marketplaceAccountId")
                    .addConstraintViolation();
            valid = false;
        }

        if (value.channel() == Channel.WEBSITE && value.marketplaceAccountId() != null
                && !value.marketplaceAccountId().isBlank()) {
            context.buildConstraintViolationWithTemplate("marketplaceAccountId must be omitted for WEBSITE channel")
                    .addPropertyNode("marketplaceAccountId")
                    .addConstraintViolation();
            valid = false;
        }

        return valid;
    }
}
