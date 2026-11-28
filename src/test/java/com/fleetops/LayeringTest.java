package com.fleetops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * NFR-14 and the layering rules of {@code docs/ARCHITECTURE.md}: each layer depends only on the layers below it
 * (ui, service, repository, domain). The imports of every main source file are read and checked, so a forbidden
 * dependency fails the build instead of waiting for a review.
 */
@Tag("architecture")
class LayeringTest {

    private static final Path MAIN = Path.of("src", "main", "java", "com", "fleetops");

    /** Every import line of every file in a package (and its sub-packages), as "File: import". */
    private static List<String> importsOf(String layer) throws IOException {
        List<String> imports = new ArrayList<>();
        try (Stream<Path> files = Files.walk(MAIN.resolve(layer))) {
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String trimmed = line.trim();
                    if (trimmed.startsWith("import ")) {
                        imports.add(file.getFileName() + ": " + trimmed);
                    }
                }
            }
        }
        assertTrue(!imports.isEmpty(), "the layer " + layer + " was found");
        return imports;
    }

    private static List<String> violations(String layer, String... forbidden) throws IOException {
        List<String> found = new ArrayList<>();
        for (String line : importsOf(layer)) {
            for (String prefix : forbidden) {
                if (line.contains(" " + prefix) || line.contains("static " + prefix)) {
                    found.add(line);
                }
            }
        }
        return found;
    }

    @Test
    void theUserInterfaceNeverTouchesRepositoriesHibernateOrJdbc() throws IOException {
        assertEquals(List.of(), violations("ui", "com.fleetops.repository.", "org.hibernate.", "jakarta.persistence.",
                "javax.sql.", "java.sql.Connection", "java.sql.Statement", "java.sql.PreparedStatement",
                "java.sql.ResultSet", "java.sql.DriverManager"));
        // java.sql.SQLException is allowed: ErrorMessages only reads the exception type to word the lost-connection
        // message (NFR-08); that is not database access.
    }

    @Test
    void servicesNeverUseSwingOrAwtWindows() throws IOException {
        assertEquals(List.of(), violations("service", "javax.swing.", "java.awt.", "com.fleetops.ui."));
    }

    @Test
    void repositoriesNeverDependOnServicesOrTheUserInterface() throws IOException {
        assertEquals(List.of(), violations("repository", "com.fleetops.service.", "com.fleetops.ui.", "javax.swing."));
    }

    @Test
    void theDomainDependsOnNoOtherLayer() throws IOException {
        assertEquals(List.of(), violations("domain", "com.fleetops.service.", "com.fleetops.repository.",
                "com.fleetops.ui.", "javax.swing."));
    }

    @Test
    void strategiesAndTheObserverDependOnNeitherServicesNorTheUserInterface() throws IOException {
        assertEquals(List.of(), violations("strategy", "com.fleetops.service.", "com.fleetops.ui.", "javax.swing."));
        assertEquals(List.of(), violations("observer", "com.fleetops.service.", "com.fleetops.ui.", "javax.swing."));
    }
}
