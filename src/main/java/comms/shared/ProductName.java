package comms.shared;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.Name;

@ConfigurationProperties("comms")
public record ProductName(@Name("product-name") String value) {
    public ProductName {
        if (value == null
                || value.isBlank()
                || value.equals("${PRODUCT_NAME}")
                || value.codePointCount(0, value.length()) > 40
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("PRODUCT_NAME must have 1 to 40 characters and no control characters.");
        }
    }
}
