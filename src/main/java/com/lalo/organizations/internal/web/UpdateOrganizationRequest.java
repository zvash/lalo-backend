package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.organization.OrganizationChanges;
import com.lalo.organizations.internal.organization.Slug;
import com.lalo.shared.CodePointLength;
import com.lalo.shared.NullOrNotBlank;
import com.lalo.shared.Text;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

record UpdateOrganizationRequest(
        @Schema(
                types = {"string", "null"},
                maxLength = 100)
        @Nullable
        @NullOrNotBlank
        @CodePointLength(max = 100)
        @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name,

        @Schema(types = {"string", "null"})
        @Nullable
        @NullOrNotBlank
        @Size(min = 3, max = 40)
        @Pattern(regexp = Slug.PATTERN)
        String slug,

        @Schema(
                types = {"string", "null"},
                maxLength = 500)
        @Nullable
        @CodePointLength(max = 500)
        String description) {
    UpdateOrganizationRequest {
        name = Text.singleLine(name);
        slug = Slug.normalize(slug);
        description = Text.multiLine(description);
    }

    OrganizationChanges changes() {
        return new OrganizationChanges(name, slug, description);
    }

    @Override
    public String toString() {
        return "UpdateOrganizationRequest[<redacted>]";
    }
}
