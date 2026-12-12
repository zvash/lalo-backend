package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.docs.Documenter;
import org.springframework.modulith.docs.Documenter.CanvasOptions;
import org.springframework.modulith.docs.Documenter.DiagramOptions;
import org.springframework.modulith.docs.Documenter.DiagramOptions.ElementsWithoutRelationships;

class DocumentationTests {

    @Test
    void writesModuleDocumentation() throws IOException {
        var modules = ApplicationModules.of(LaloApplication.class);
        var diagrams = DiagramOptions.defaults().withElementsWithoutRelationships(ElementsWithoutRelationships.VISIBLE);
        new Documenter(modules).writeDocumentation(diagrams, CanvasOptions.defaults());

        var output = Path.of("target", "spring-modulith-docs");
        var overview = Files.readString(output.resolve("components.puml"));
        var index = Files.readString(output.resolve("all-docs.adoc"));
        assertThat(index).contains("components.puml");
        for (var module : modules) {
            var diagram = "module-" + module.getIdentifier() + ".puml";
            var canvas = "module-" + module.getIdentifier() + ".adoc";
            assertThat(overview).contains(module.getDisplayName());
            assertThat(output.resolve(diagram)).isNotEmptyFile();
            assertThat(output.resolve(canvas)).isNotEmptyFile();
            assertThat(index).contains(diagram, canvas);
        }
    }
}
