package comms.shared;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

class ProductNameTests {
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
