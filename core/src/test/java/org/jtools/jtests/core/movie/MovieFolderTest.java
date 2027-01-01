package org.jtools.jtests.core.movie;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 - 2027 jtools.org
 * %%
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 * 
 *      http://www.apache.org/licenses/LICENSE-2.0
 * 
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 * #L%
 */

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;

import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class MovieFolderTest {

    @Test
    void listsTheMoviesNewestFirstAndDeletesThemOnly(@TempDir Path folder) throws Exception {
        MovieFolder demos = new MovieFolder(folder.resolve("exports"));
        assertEquals(List.of(), demos.list(), "no folder yet: none");
        Path exports = Files.createDirectories(folder.resolve("exports"));
        String older = MovieFolder.fileName("OrderTea", LocalDateTime.of(2026, 12, 10, 9, 0), MovieFormat.GIF);
        String newer = MovieFolder.fileName("OrderTea", LocalDateTime.of(2026, 12, 11, 9, 0), MovieFormat.MP4);
        Files.writeString(exports.resolve(older), "gif");
        Files.writeString(exports.resolve(newer), "mp4 movie");
        Files.writeString(MovieFolder.part(exports.resolve("Half-demo-20261212-090000.gif")), "being written");
        Files.writeString(exports.resolve("Suite-export.zip"), "an export");

        List<MovieFolder.Movie> movies = demos.list();
        assertEquals(List.of(newer, older), movies.stream().map(MovieFolder.Movie::fileName).toList(), "a part being written and an export are no movies");
        assertEquals("OrderTea", movies.getFirst().test());
        assertEquals(MovieFormat.MP4, movies.getFirst().format());
        assertEquals(9, movies.getFirst().size());

        assertEquals("movie.notAMovie", assertThrows(JTestsException.class, () -> demos.delete("Suite-export.zip")).said().key());
        assertEquals("movie.notAMovie", assertThrows(JTestsException.class, () -> demos.delete("../exports/" + older)).said().key());
        demos.delete(older);
        assertFalse(Files.exists(exports.resolve(older)));
        assertTrue(Files.exists(exports.resolve("Suite-export.zip")));
        assertEquals("movie.notThere", assertThrows(JTestsException.class, () -> demos.delete(older)).said().key());
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void convertsAMovieBesideItNeverOverAnother(@TempDir Path folder) throws Exception {
        Path program = Files.createDirectories(folder.resolve("ffmpeg"));
        FfmpegTest.standIn(program, "' E webm  WebM' ' E gif  GIF'", "' V....D libvpx-vp9  VP9' ' V....D gif  GIF'", false);
        Ffmpeg ffmpeg = Ffmpeg.in(program.toString()).orElseThrow();
        Path exports = Files.createDirectories(folder.resolve("exports"));
        String gif = MovieFolder.fileName("OrderTea", LocalDateTime.of(2026, 12, 10, 9, 0), MovieFormat.GIF);
        Files.writeString(exports.resolve(gif), "gif");
        try (MovieFolder demos = new MovieFolder(exports)) {
            assertEquals("demos.sameFormat", assertThrows(JTestsException.class, () -> demos.convert(gif, MovieFormat.GIF, ffmpeg)).said().key());
            assertEquals("movie.notWritable", assertThrows(JTestsException.class, () -> demos.convert(gif, MovieFormat.MP4, ffmpeg)).said().key());
            MovieFolder.Conversion started = demos.convert(gif, MovieFormat.WEBM, ffmpeg);
            String webm = gif.replace(".gif", ".webm");
            assertEquals(webm, started.to());
            for (int i = 0; i < 500 && demos.conversion().status() == MovieFolder.Conversion.Status.CONVERTING; i++) Thread.sleep(10);
            assertEquals(MovieFolder.Conversion.Status.DONE, demos.conversion().status(), String.valueOf(demos.conversion()));
            assertEquals("movie", Files.readString(exports.resolve(webm)));
            assertFalse(Files.exists(MovieFolder.part(exports.resolve(webm))), "the part written moved to its name");
            assertEquals(2, demos.list().size());
            assertEquals("demos.alreadyThere", assertThrows(JTestsException.class, () -> demos.convert(gif, MovieFormat.WEBM, ffmpeg)).said().key());
        }
    }

    @Test
    @EnabledOnOs({OS.LINUX, OS.MAC})
    void saysWhyAConversionFailedLeavingNoPart(@TempDir Path folder) throws Exception {
        Path program = Files.createDirectories(folder.resolve("ffmpeg"));
        FfmpegTest.standIn(program, "' E mp4  MP4'", "' V....D mpeg4  MPEG-4 part 2'", true);
        Ffmpeg ffmpeg = Ffmpeg.in(program.toString()).orElseThrow();
        Path exports = Files.createDirectories(folder.resolve("exports"));
        String gif = MovieFolder.fileName("OrderTea", LocalDateTime.of(2026, 12, 10, 9, 0), MovieFormat.GIF);
        Files.writeString(exports.resolve(gif), "gif");
        try (MovieFolder demos = new MovieFolder(exports)) {
            demos.convert(gif, MovieFormat.MP4, ffmpeg);
            for (int i = 0; i < 500 && demos.conversion().status() == MovieFolder.Conversion.Status.CONVERTING; i++) Thread.sleep(10);
            MovieFolder.Conversion failed = demos.conversion();
            assertEquals(MovieFolder.Conversion.Status.FAILED, failed.status());
            assertTrue(failed.failure().english().contains("Unknown encoder"), failed.failure().english());
            assertEquals(List.of(gif), demos.list().stream().map(MovieFolder.Movie::fileName).toList(), "nothing left of it");
            assertFalse(Files.exists(MovieFolder.part(exports.resolve(gif.replace(".gif", ".mp4")))));
        }
    }
}
