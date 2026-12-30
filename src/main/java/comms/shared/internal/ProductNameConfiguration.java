package comms.shared.internal;

import comms.shared.ProductName;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
class ProductNameConfiguration {
    @Bean
    ProductName productName(@Value("${comms.product-name}") String name) {
        return new ProductName(name);
    }
}
