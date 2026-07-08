package com.company.oms.order.validation.port;

import java.util.Collection;
import java.util.Set;

/**
 * Port for resolving which SKU codes exist in the product catalog.
 */
public interface ProductCatalogPort {

    Set<String> findExistingSkuCodes(Collection<String> skuCodes);
}
