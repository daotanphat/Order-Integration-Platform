package com.company.oms.order.validation;

import com.company.oms.order.validation.port.CustomerValidationPort;
import com.company.oms.order.validation.port.OrderDuplicateCheckPort;
import com.company.oms.order.validation.port.ProductCatalogPort;
import com.company.oms.order.validation.port.WarehouseValidationPort;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * Wires order validation when all lookup ports are provided by future persistence adapters.
 */
@Configuration
@ConditionalOnBean({
        OrderDuplicateCheckPort.class,
        CustomerValidationPort.class,
        ProductCatalogPort.class,
        WarehouseValidationPort.class
})
public class OrderValidationConfiguration {

    @Bean
    public OrderValidator duplicateOrderValidator(OrderDuplicateCheckPort duplicateCheckPort) {
        return new DuplicateOrderValidator(duplicateCheckPort);
    }

    @Bean
    public OrderValidator customerValidator(CustomerValidationPort customerValidationPort) {
        return new CustomerValidator(customerValidationPort);
    }

    @Bean
    public OrderValidator missingProductValidator(ProductCatalogPort productCatalogPort) {
        return new MissingProductValidator(productCatalogPort);
    }

    @Bean
    public OrderValidator quantityValidator() {
        return new QuantityValidator();
    }

    @Bean
    public OrderValidator warehouseValidator(WarehouseValidationPort warehouseValidationPort) {
        return new WarehouseValidator(warehouseValidationPort);
    }

    @Bean
    public OrderValidationService orderValidationService(List<OrderValidator> validators) {
        return new OrderValidationServiceImpl(validators);
    }
}
