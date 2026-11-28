package com.fleetops;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

/**
 * Every test class carries exactly one category tag, so that {@code mvn test -Punit}, {@code -Pintegration},
 * {@code -Pui} and {@code -Parchitecture} (and the IDE run configurations) select what they say. The test sources are
 * read, so a new test class without a tag fails the build instead of silently falling out of every profile.
 *
 * <ul>
 *   <li>{@code unit}: plain JUnit and Mockito, no database, no Swing components;</li>
 *   <li>{@code integration}: the real schema (H2 in MySQL mode) or the whole application;</li>
 *   <li>{@code ui}: Swing components and the event thread (some need a display);</li>
 *   <li>{@code architecture}: rules read from the sources (layering, tags).</li>
 * </ul>
 */
@Tag("architecture")
class TestTagsTest {

    private static final Path TESTS = Path.of("src", "test", "java");
    private static final Set<String> CATEGORIES = Set.of("unit", "integration", "ui", "architecture");
    private static final Pattern TEST_METHOD = Pattern.compile("@(Test|TestFactory|ParameterizedTest|RepeatedTest)\\b");
    private static final Pattern CATEGORY_TAG = Pattern.compile("@Tag\\(\"([a-z]+)\"\\)");

    private static List<Path> testClasses() throws IOException {
        try (Stream<Path> files = Files.walk(TESTS)) {
            List<Path> result = new ArrayList<>();
            for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                if (TEST_METHOD.matcher(Files.readString(file, StandardCharsets.UTF_8)).find()) {
                    result.add(file);
                }
            }
            return result;
        }
    }

    @Test
    void everyTestClassHasExactlyOneCategoryTag() throws IOException {
        List<String> problems = new ArrayList<>();
        List<Path> classes = testClasses();
        assertTrue(classes.size() > 100, "the test sources were found");
        for (Path file : classes) {
            Matcher matcher = CATEGORY_TAG.matcher(Files.readString(file, StandardCharsets.UTF_8));
            List<String> tags = new ArrayList<>();
            while (matcher.find()) {
                tags.add(matcher.group(1));
            }
            List<String> categories = tags.stream().filter(CATEGORIES::contains).distinct().toList();
            if (categories.size() != 1) {
                problems.add(file.getFileName() + " has the category tags " + categories
                        + "; it needs exactly one of " + CATEGORIES);
            }
        }
        assertEquals(List.of(), problems);
    }
}
