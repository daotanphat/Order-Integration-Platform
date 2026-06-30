package com.company.oms.integration.imports.api.dto;

import java.util.List;

import com.company.oms.shared.domain.Channel;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import com.company.oms.integration.imports.api.validation.ValidImportOrder;

@ValidImportOrder
public record ImportOrderRequestDto(
        @NotNull Channel channel,
        @Size(max = 128) String marketplaceAccountId,
        @NotBlank @Size(max = 128) String externalOrderId,
        @NotBlank @Size(min = 3, max = 3) String currency,
        @NotEmpty @Size(max = 100) List<@Valid ImportOrderLineRequestDto> lines,
        @NotNull @Valid BuyerRequestDto buyer,
        @NotNull @Valid ShippingAddressRequestDto shippingAddress,
        @Valid PaymentRequestDto payment
) {
}
