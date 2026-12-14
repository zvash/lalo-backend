package com.lalo.organizations.internal.web;

import com.lalo.organizations.internal.organization.OrganizationChanges;
import com.lalo.organizations.internal.organization.Slug;
import com.lalo.shared.CodePointLength;
import com.lalo.shared.NullOrNotBlank;
import com.lalo.shared.Text;
import jakarta.validation.constraints.*;
import org.jspecify.annotations.Nullable;

record UpdateOrganizationRequest(
        @Nullable @NullOrNotBlank @CodePointLength(max = 100) @Pattern(regexp = Text.SINGLE_LINE_PATTERN)
        String name,

        @Nullable @NullOrNotBlank @Size(min = 3, max = 40) @Pattern(regexp = Slug.PATTERN)
        String slug,

        @Nullable @CodePointLength(max = 500) String description) {
    UpdateOrganizationRequest {
        name = Text.singleLine(name);
        slug = Slug.normalize(slug);
        description = Text.multiLine(description); // Q3
    }

    OrganizationChanges changes() {
        return new OrganizationChanges(name, slug, description);
    }

    @Override
    public String toString() {
        return "UpdateOrganizationRequest[<redacted>]";
    }
}
