package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.organization.NewOrganization;
import com.lalo.organizations.internal.organization.Slug;
import com.lalo.shared.CodePointLength;
import com.lalo.shared.Text;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

record CreateOrganizationRequest(
        @NotBlank @CodePointLength(max = 100) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name,

        @NotBlank @Size(min = 3, max = 40) @Pattern(regexp = Slug.PATTERN)
        String slug,

        @Nullable @CodePointLength(max = 500) String description) {
    CreateOrganizationRequest {
        name = Text.singleLine(name);
        slug = Slug.normalize(slug);
        description = Text.multiLine(description);
        if (description != null && description.isBlank()) description = null; // Q3
    }

    NewOrganization toNew() {
        return new NewOrganization(name, slug, description);
    }

    @Override
    public String toString() {
        return "CreateOrganizationRequest[<redacted>]";
    }
}
