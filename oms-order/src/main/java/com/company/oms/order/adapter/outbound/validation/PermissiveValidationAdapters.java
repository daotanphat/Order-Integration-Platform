package com.company.oms.order.adapter.outbound.validation;

import java.util.Collection;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

import org.springframework.stereotype.Component;

import com.company.oms.order.validation.port.CustomerValidationPort;
import com.company.oms.order.validation.port.ProductCatalogPort;
import com.company.oms.order.validation.port.WarehouseValidationPort;

/**
 * MVP adapters: accept non-blank references; reject SKUs prefixed with INVALID-.
 */
@Component
public class PermissiveValidationAdapters implements CustomerValidationPort, ProductCatalogPort, WarehouseValidationPort {

    private static final String DEFAULT_WAREHOUSE = "MAIN";

    @Override
    public boolean isValidCustomer(String customerId) {
        return customerId != null && !customerId.isBlank();
    }

    @Override
    public Set<String> findExistingSkuCodes(Collection<String> skuCodes) {
        Set<String> existing = new HashSet<>();
        if (skuCodes == null) {
            return existing;
        }
        for (String sku : skuCodes) {
            if (sku != null && !sku.isBlank() && !sku.toUpperCase(Locale.ROOT).startsWith("INVALID-")) {
                existing.add(sku);
            }
        }
        return existing;
    }

    @Override
    public boolean isValidWarehouse(String warehouseCode) {
        return warehouseCode != null
                && !warehouseCode.isBlank()
                && (DEFAULT_WAREHOUSE.equalsIgnoreCase(warehouseCode) || warehouseCode.length() <= 32);
    }
}
