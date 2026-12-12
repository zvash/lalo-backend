# OpenAPI 3.1 validation

The [OpenAPI Initiative](https://spec.openapis.org/oas/) publishes these files under the [Apache License 2.0](LICENSE.txt).
They are unmodified copies of the following resources.

| File | Source |
|---|---|
| schema-base.json | [schema-base/2026-11-05](https://spec.openapis.org/oas/3.1/schema-base/2026-11-05) |
| schema.json | [schema/2026-11-05](https://spec.openapis.org/oas/3.1/schema/2026-11-05) |
| dialect.json | [dialect/2024-11-10](https://spec.openapis.org/oas/3.1/dialect/2024-11-10) |
| meta.json | [meta/2024-11-10](https://spec.openapis.org/oas/3.1/meta/2024-11-10) |

Use `schema-base.json` as the entry point to validate embedded schemas too. When upgrading, update the URI mappings
in `OpenApiSchema` and run `OpenApiSchemaTests` offline. The networknt dependency supplies the Draft 2020-12 resources.
