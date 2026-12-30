package comms.shared;

public record ProductName(String value) {
    public ProductName {
        if (value == null
                || value.isBlank()
                || value.codePointCount(0, value.length()) > 40
                || value.codePoints().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("PRODUCT_NAME must have 1 to 40 characters and no control characters.");
        }
    }
}
