/*
 * Copyright Romain Manni-Bucau
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.github.rmannibucau.asciidocat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AsciidocatTest {
    private static final Pattern TERMINAL_ESCAPE = Pattern.compile("\u001b(?:\\[[0-9;]*m|\\]8;[^\u001b]*\u001b\\\\)");

    @Test
    void rendersMarkdownFencesWithoutReflowingCode(@TempDir final Path dir) throws IOException {
        final var file = Files.writeString(dir.resolve("fences.md"), """
                Before with `inline` code.
                ```bash
                first
                  second

                third
                ```
                After.
                """);
        assertEquals("""
                Before with inline code.

                first
                  second

                third

                After.
                """, render(file));
    }

    @Test
    void padsHighlightedCodeRowsToTheSameWidth(@TempDir final Path dir) throws IOException {
        final var file = Files.writeString(dir.resolve("block.adoc"), """
                [source,bash]
                ----
                echo "hello"

                  exit 0
                ----
                """);
        final var rows = render(file, "--color=always").lines().toList();
        final var background = rows.get(0).substring(0, rows.get(0).indexOf('m') + 1);
        assertTrue(background.startsWith("\u001b[48;2;"));
        assertTrue(rows.stream().allMatch(row -> row.startsWith(background) && row.endsWith(Ansi.RESET)));
        final var blankRow = " ".repeat(14);
        assertEquals(List.of(blankRow, " echo \"hello\" ", blankRow, "   exit 0" + " ".repeat(5), blankRow),
                rows.stream().map(row -> TERMINAL_ESCAPE.matcher(row).replaceAll("")).toList());
        assertEquals("echo \"hello\"\n\n  exit 0\n", render(file));
    }

    @Test
    void keepsSingleLineHighlightedCodeCompact(@TempDir final Path dir) throws IOException {
        final var file = Files.writeString(dir.resolve("block.adoc"), "[source,bash]\n----\necho hello\n----\n");
        assertEquals("echo hello\n", TERMINAL_ESCAPE.matcher(render(file, "--color=always")).replaceAll(""));
    }

    @Test
    void keepsAsciiDocSourceBlocksAndIncludes(@TempDir final Path dir) throws IOException {
        Files.writeString(dir.resolve("example.inc"), "first\n  second\n");
        final var file = Files.writeString(dir.resolve("example.adoc"), """
                [source,bash]
                ----
                include::example.inc[]
                ----
                """);
        assertEquals("first\n  second\n", render(file));
    }

    @Test
    void alignsTableBordersAndKeepsWrappedHyperlinksIntact(@TempDir final Path dir) throws IOException {
        final var url = "https://example.com/" + "long-path".repeat(45);
        final var label = "wrapped".repeat(60);
        final var file = Files.writeString(dir.resolve("table.adoc"), """
                [cols="1,3,4",options="header"]
                |===
                |Guide |`argv` |Notes
                |https://example.com[Short guide] |`["demo"]` |A short note.
                |link:%s[%s] |`["demo"]` |Another note.
                |===
                """.formatted(url, label));

        for (final var color : new String[]{"--no-color", "--color=always"}) {
            final var raw = render(file, color);
            final var table = TERMINAL_ESCAPE.matcher(raw).replaceAll("");
            final var lines = table.lines().toList();
            assertTrue(table.contains("Short guide"));
            assertTrue(!table.contains("\u001b"));
            assertTrue(lines.stream().allMatch(line -> line.length() == lines.get(0).length()), table);
            final var firstColumn = new StringBuilder();
            for (final var line : lines) {
                if (line.startsWith("│")) {
                    final var cell = line.substring(1, line.indexOf('│', 1)).strip();
                    if (!cell.equals("Guide") && !cell.equals("Short guide")) {
                        firstColumn.append(cell);
                    }
                }
            }
            assertEquals(label, firstColumn.toString());
            assertTrue(raw.lines().filter(line -> line.contains(url)).count() > 1);
        }
    }

    private String render(final Path file) throws IOException {
        return render(file, "--no-color");
    }

    private String render(final Path file, final String color) throws IOException {
        final var stdout = System.out;
        final var captured = new ByteArrayOutputStream();
        try (final var out = new PrintStream(captured, false, UTF_8)) {
            System.setOut(out);
            Asciidocat.main(color, file.toString());
        } finally {
            System.setOut(stdout);
        }
        return captured.toString(UTF_8);
    }
}
