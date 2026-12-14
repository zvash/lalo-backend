package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.Test;

class ErrorCodeCatalogTests {

    private static final List<ErrorCode> CODES = productionErrorCodes();

    private static List<ErrorCode> productionErrorCodes() {
        var classes = new ClassFileImporter()
                .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
                .importPackages("com.lalo");
        return classes.stream()
                .filter(JavaClass::isEnum)
                .filter(type -> type.isAssignableTo(ErrorCode.class))
                .flatMap(type -> Arrays.stream(type.reflect().getEnumConstants()))
                .map(ErrorCode.class::cast)
                .toList();
    }

    @Test
    void forbiddenCodesAreReviewed() {
        assertThat(CODES)
                .filteredOn(code -> code.httpStatus() == 403)
                .extracting(ErrorCode::code)
                .isSubsetOf(
                        "FORBIDDEN",
                        "EMAIL_NOT_VERIFIED",
                        "NOT_A_MEMBER",
                        "INVITATION_EMAIL_MISMATCH",
                        "NOT_GROUP_CREATOR",
                        "REMOVED_BY_CREATOR");
    }

    @Test
    void productionErrorCodesAreUniqueAndHaveStableNamesStatusesAndTitles() {
        assertThat(CODES).containsAll(Arrays.asList(CommonErrorCode.values()));
        assertThat(CODES).extracting(ErrorCode::code).doesNotHaveDuplicates();
        for (var code : CODES) {
            assertThat(code.code()).isEqualTo(((Enum<?>) code).name()).matches("^[A-Z][A-Z0-9_]*$");
            assertThat(code.httpStatus()).as(code.code()).isBetween(400, 599);
            assertThat(code.title())
                    .as(code.code())
                    .isNotBlank()
                    .hasSizeLessThanOrEqualTo(80)
                    .endsWith(".");
        }
    }
}
