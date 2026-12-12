package com.lalo.shared.internal.web;

import com.networknt.schema.Schema;
import com.networknt.schema.SchemaLocation;
import com.networknt.schema.SchemaRegistry;
import com.networknt.schema.SpecificationVersion;
import java.util.Map;

/** Official OAS 3.1 schema-base and its references. The validator bundles the Draft 2020-12 meta-schemas. */
final class OpenApiSchema {
    private static final String OAS = "https://spec.openapis.org/oas/3.1/";
    private static final String BASE = OAS + "schema-base/2026-11-05";
    private static final String LOCAL = "classpath:openapi/schema/";

    static final Schema DOCUMENT = SchemaRegistry.withDefaultDialect(
                    SpecificationVersion.DRAFT_2020_12,
                    registry -> registry.schemaLoader(loader -> loader.fetchRemoteResources(false)
                            .schemaIdResolvers(ids -> ids.mappings(Map.of(
                                    BASE,
                                    LOCAL + "schema-base.json",
                                    OAS + "schema/2026-11-05",
                                    LOCAL + "schema.json",
                                    OAS + "dialect/2024-11-10",
                                    LOCAL + "dialect.json",
                                    OAS + "meta/2024-11-10",
                                    LOCAL + "meta.json")))))
            .getSchema(SchemaLocation.of(BASE));

    private OpenApiSchema() {}
}
