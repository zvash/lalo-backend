package comms.shared.internal;

import comms.shared.ProductName;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ProductName.class)
class ProductNameConfiguration {}
