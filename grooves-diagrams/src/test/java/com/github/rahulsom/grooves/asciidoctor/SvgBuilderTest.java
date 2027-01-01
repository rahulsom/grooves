package com.github.rahulsom.grooves.asciidoctor;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

public class SvgBuilderTest {
    @Test
    void rendersEventsThatAllShareOneDate(@TempDir Path directory) throws IOException {
        Path diagram = directory.resolve("same-day.svg");
        var builder = new SvgBuilder("""
                |Patient,1,John Lennon
                  + 1 2016-01-02 created as John Lennon
                  + 2 2016-01-02 performed FLUSHOT
                  + 3 2016-01-02 paid
                """);

        builder.write(diagram.toFile());

        String svg = Files.readString(diagram);
        Assertions.assertFalse(svg.contains("class=\"stem\""));
        Assertions.assertTrue(svg.contains(">1</text>"));
        Assertions.assertTrue(svg.contains(">2</text>"));
        Assertions.assertTrue(svg.contains(">3</text>"));
        var events = builder.getAllEvents();
        for (int i = 1; i < events.size(); i++) {
            Assertions.assertTrue(events.get(i).getX() > events.get(i - 1).getX());
            Assertions.assertTrue(events.get(i).getY() < events.get(i - 1).getY());
        }
        builder.write(diagram.toFile());
        Assertions.assertEquals(svg, Files.readString(diagram));
    }

    @Test
    void leavesRoomForConcurrentEventsAcrossLanes(@TempDir Path directory) {
        var builder = new SvgBuilder("""
                |Patient,1,John Lennon
                  + 1 2016-01-02 paid
                  + 2 2016-01-02 paid
                  + 3 2016-01-03 paid
                |Patient,2,Ringo Starr
                  + 4 2016-01-02 paid
                  + 5 2016-01-03 paid
                """);
        builder.write(directory.resolve("parallel.svg").toFile());

        var events = builder.getAllEvents();
        var first = events.get(0);
        var simultaneous = events.get(1);
        var following = events.get(2);
        double distance = Math.hypot(simultaneous.getX() - first.getX(), simultaneous.getY() - first.getY());
        Assertions.assertEquals(2 * Constants.EVENT_RADIUS + 1.4, distance, 0.1);
        Assertions.assertEquals(Constants.EVENT_SPACE, following.getX() - simultaneous.getX());
        Assertions.assertEquals(first.getX(), events.get(3).getX());
        Assertions.assertEquals(following.getX(), events.get(4).getX());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "SimpleEvents",
                "RevertEvent",
                "RevertEventEffective",
                "RevertOnRevert",
                "RevertOnRevertEffective",
                "MergeAggregates",
                "MergeAggregatesEffective",
                "RevertMergeBefore",
                "RevertMergeAfter",
                "JoinExample",
                "DisjoinExample",
                "ParallelEvents",
                "ConcurrentEvents"
            })
    public void test(final String name) throws IOException {
        File file = Files.createTempFile("SimpleEvents", "svg").toFile();

        String inputText = null;
        try (InputStream stream = this.getClass().getResourceAsStream("/" + name + ".esdiag.txt")) {
            if (stream != null) {
                inputText = new String(stream.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        new SvgBuilder(inputText).write(file);
        if (!new File("src/test/resources/" + name + ".esdiag.svg").exists()) {
            Files.write(
                    new File("src/test/resources/" + name + ".esdiag.svg").toPath(), Files.readAllBytes(file.toPath()));
        }

        String expectedText = null;
        try (InputStream stream1 = this.getClass().getResourceAsStream("/" + name + ".esdiag.svg")) {
            if (stream1 != null) {
                expectedText = new String(stream1.readAllBytes(), StandardCharsets.UTF_8);
            }
        }
        Assertions.assertEquals(expectedText, Files.readString(file.toPath()));
    }
}
