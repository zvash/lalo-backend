package comms.organizations.internal.web;

import comms.organizations.internal.membership.Usernames;
import comms.organizations.internal.organization.NewOrganization;
import comms.organizations.internal.organization.Slug;
import comms.shared.CodePointLength;
import comms.shared.Text;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

record CreateOrganizationRequest(
        @Schema(maxLength = 100) @NotBlank @CodePointLength(max = 100) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name,

        @NotBlank @Size(min = 3, max = 40) @Pattern(regexp = Slug.PATTERN)
        String slug,

        @Schema(
                types = {"string", "null"},
                maxLength = 500)
        @Nullable
        @CodePointLength(max = 500)
        String description,

        @Schema(
                types = {"string", "null"},
                minLength = 3,
                maxLength = 32,
                description =
                        "Optional. Use letters a-z and digits with single dots, underscores or hyphens between them. If omitted, we keep your stored username or generate one.")
        @Nullable
        @Size(min = 3, max = 32)
        @Pattern(regexp = Usernames.API_PATTERN)
        String username) {
    CreateOrganizationRequest {
        username = Usernames.normalize(username);
        name = Text.singleLine(name);
        slug = Slug.normalize(slug);
        description = Text.multiLine(description);
        if (description != null && description.isBlank()) description = null;
    }

    NewOrganization toNew() {
        return new NewOrganization(name, slug, description, username);
    }

    @Override
    public String toString() {
        return "CreateOrganizationRequest[<redacted>]";
    }
}
