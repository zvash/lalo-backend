package comms.shared;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class ProductNameTests {
    @EnableConfigurationProperties(ProductName.class)
    static class Settings {}

    @Test
    void startupRequiresAResolvedName() {
        var context = new ApplicationContextRunner()
                .withUserConfiguration(Settings.class)
                .withPropertyValues("comms.product-name=${PRODUCT_NAME}");
        context.withInitializer(c -> c.getEnvironment().getPropertySources().remove("systemEnvironment"))
                .run(c -> assertThat(c).hasFailed());
        context.withPropertyValues("PRODUCT_NAME=Zebra")
                .run(c -> assertThat(c.getBean(ProductName.class).value()).isEqualTo("Zebra"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"   ", "Zebra\r\nBcc: extra", "Ze\tbra", "Ze\u0085bra"})
    void rejectsMissingNamesAndControls(String name) {
        assertThatIllegalArgumentException().isThrownBy(() -> new ProductName(name));
    }

    @Test
    void countsUnicodeCodePoints() {
        var longest = "🦓".repeat(40);
        assertThat(new ProductName("Z").value()).isEqualTo("Z");
        assertThat(new ProductName(longest).value()).isEqualTo(longest);
        assertThatIllegalArgumentException().isThrownBy(() -> new ProductName(longest + "x"));
    }
}
