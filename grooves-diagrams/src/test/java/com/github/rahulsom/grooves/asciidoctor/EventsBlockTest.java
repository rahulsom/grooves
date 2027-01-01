package com.github.rahulsom.grooves.asciidoctor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.asciidoctor.Asciidoctor;
import org.asciidoctor.Options;
import org.asciidoctor.SafeMode;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class EventsBlockTest {
    @Test
    void embedsEventDescriptionsInHtml(@TempDir Path directory) throws IOException {
        Path source = directory.resolve("example.adoc");
        Path html = directory.resolve("example.html");
        Files.writeString(source, """
                [esdiag,events]
                ....
                |Patient,1,John Lennon
                  + 1 2016-01-02 created as John Lennon <example>
                  - 2 2016-01-03 performed FLUSHOT
                  + 3 2016-01-04 .
                |Patient,2,Ringo Starr
                  + 4 2016-01-05 created as Ringo Starr
                ....
                """);
        try (Asciidoctor asciidoctor = Asciidoctor.Factory.create()) {
            asciidoctor.convertFile(source.toFile(), options(directory, SafeMode.SAFE));
            String interactive = Files.readString(html);
            Assertions.assertTrue(interactive.contains("<object type=\"image/svg+xml\" data=\"events.svg\">"));
            Assertions.assertTrue(interactive.contains("<img src=\"events.svg\" alt=\"John Lennon"));
            assertEventDetails(interactive);

            String svg = Files.readString(directory.resolve("events.svg"));
            Assertions.assertTrue(svg.contains("<title>1 (2016-01-02) created as John Lennon &lt;example&gt;</title>"));

            asciidoctor.convertFile(source.toFile(), options(directory, SafeMode.SECURE));
            String secure = Files.readString(html);
            Assertions.assertFalse(secure.contains("<object"));
            Assertions.assertTrue(secure.contains("<img src=\"events.svg\" alt=\"John Lennon"));
            assertEventDetails(secure);
        }
    }

    private void assertEventDetails(String html) {
        int start = html.indexOf("<details>");
        Assertions.assertTrue(start >= 0, "Expected a native disclosure for event details");
        String details = html.substring(start, html.indexOf("</details>", start));
        Assertions.assertTrue(details.contains("<summary class=\"title\">Event details</summary>"));
        Assertions.assertTrue(details.contains("""
                <code>|Patient,1,John Lennon
                  + 1 2016-01-02 created as John Lennon &lt;example&gt;
                  - 2 2016-01-03 performed FLUSHOT
                  + 3 2016-01-04 .
                |Patient,2,Ringo Starr
                  + 4 2016-01-05 created as Ringo Starr</code></pre>
                """));
    }

    private Options options(Path output, SafeMode safeMode) {
        return Options.builder()
                .safe(safeMode)
                .baseDir(output.toFile())
                .toDir(output.toFile())
                .build();
    }
}
