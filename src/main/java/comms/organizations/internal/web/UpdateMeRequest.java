package comms.organizations.internal.web;

import comms.organizations.internal.profile.ProfileChanges;
import comms.organizations.internal.profile.ProfileDefaults;
import comms.shared.CodePointLength;
import comms.shared.NullOrNotBlank;
import comms.shared.Text;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Pattern;
import org.jspecify.annotations.Nullable;

@Schema(description = "Missing and null fields stay unchanged. Change your email in Keycloak.")
record UpdateMeRequest(
        @Schema(
                types = {"string", "null"},
                maxLength = 100)
        @NullOrNotBlank
        @CodePointLength(max = 100)
        @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        @Nullable
        String fullName,

        @Schema(
                types = {"string", "null"},
                maxLength = 100)
        @NullOrNotBlank
        @CodePointLength(max = 100)
        @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        @Nullable
        String displayName,

        @Schema(
                types = {"string", "null"},
                description = "UTC or a named IANA region.")
        @IanaTimeZone
        @Nullable
        String timeZone,

        @Schema(
                types = {"string", "null"},
                maxLength = 35,
                description =
                        "A BCP 47 language tag stored for later use. Phase 1 apps and backend text are English for every value.")
        @LanguageTag
        @Nullable
        String locale) {
    UpdateMeRequest {
        fullName = Text.singleLine(fullName);
        displayName = Text.singleLine(displayName);
    }

    ProfileChanges changes() {
        return new ProfileChanges(fullName, displayName, timeZone, ProfileDefaults.canonicalLocale(locale));
    }

    @Override
    public String toString() {
        return "UpdateMeRequest[<redacted>]";
    }
}
