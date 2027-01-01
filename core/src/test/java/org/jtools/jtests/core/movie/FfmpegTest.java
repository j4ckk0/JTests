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

import static org.jtools.jtests.core.movie.FilmTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

/** Against a stand-in: the program's own computer may have no FFmpeg, and the test must not depend on the one it has. */
@EnabledOnOs({OS.LINUX, OS.MAC})
class FfmpegTest {

    /** An ffmpeg that lists what it is told to, and writes its arguments and the bytes it read; {@code fails}: exits 1. */
    static Path standIn(Path folder, String muxers, String encoders, boolean fails) throws Exception {
        Path program = folder.resolve("ffmpeg");
        Files.writeString(program, """
                #!/bin/sh
                case "$2" in
                  -muxers) printf '%s\\n' "File formats:" " D. = Demuxing supported" " -- " MUXERS ;;
                  -encoders) printf '%s\\n' "Encoders:" " ------" ENCODERS ;;
                  *) for last; do :; done
                     printf '%s\\n' "$@" > "$(dirname "$0")/arguments.txt"
                     wc -c > "$(dirname "$0")/read.txt"
                     FAILS
                     printf 'movie' > "$last" ;;
                esac
                """.replace("MUXERS", muxers).replace("ENCODERS", encoders)
                .replace("FAILS", fails ? "echo 'Unknown encoder' >&2; exit 1" : ":"));
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));
        return program;
    }

    @Test
    void isTheFirstOnThePathAndWritesWhatItsBuildCan(@TempDir Path folder) throws Exception {
        standIn(folder, "' E mp4             MP4 (MPEG-4 Part 14)' ' E webm            WebM'", "' V....D mpeg4   MPEG-4 part 2'", false);
        Ffmpeg ffmpeg = Ffmpeg.in("/nowhere" + File.pathSeparator + folder).orElseThrow();
        assertEquals(folder.resolve("ffmpeg"), ffmpeg.program());
        assertEquals(Set.of(MovieFormat.MP4), ffmpeg.formats(), "no WebM without a VP8, VP9 or AV1 encoder");
        assertTrue(Ffmpeg.in("/nowhere").isEmpty());
    }

    @Test
    void readsTheNamesOfItsLists() {
        String muxers = "File formats:\n D. = Demuxing supported\n .E = Muxing supported\n --\n  E mp4             MP4\n DE matroska,webm  Matroska\n D  mov,mp4,m4a  QuickTime\n";
        assertEquals(Set.of("mp4", "matroska", "webm"), Ffmpeg.names(muxers, "E"));
        String encoders = "Encoders:\n V..... = Video\n ------\n V....D libvpx-vp9   VP9\n A....D aac   AAC\n";
        assertTrue(Ffmpeg.names(encoders, "V").contains("libvpx-vp9"));
        assertFalse(Ffmpeg.names(encoders, "V").contains("aac"));
    }

    @Test
    void passesTheFramesTenASecondAndAsksForNoCodec(@TempDir Path folder) throws Exception {
        standIn(folder, "", "", false);
        Ffmpeg ffmpeg = Ffmpeg.in(folder.toString()).orElseThrow();
        Path out = folder.resolve("demo.webm");
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            film.add(frame(0x00ff00, 1_250));
            film.end(1_000);
            ffmpeg.write(film, MovieFormat.WEBM, out);
            // 2.25 s, the last frame held 2 s: 22 frames, the red one at 0, 0.1 and 0.2 s, then the green one
            long expected = 3 * Files.size(film.shots().get(0).jpeg()) + 19 * Files.size(film.shots().get(1).jpeg());
            assertEquals(expected, Long.parseLong(Files.readString(folder.resolve("read.txt")).strip()));
        }
        assertEquals("movie", Files.readString(out));
        List<String> arguments = Files.readAllLines(folder.resolve("arguments.txt"));
        assertEquals(1, arguments.stream().filter("-c:v"::equals).count(), "only the frames' own: JPEG, read");
        assertEquals("mjpeg", arguments.get(arguments.indexOf("-c:v") + 1));
        assertEquals(List.of("-f", "webm", out.toString()), arguments.subList(arguments.size() - 3, arguments.size()));
    }

    @Test
    void asksAnMp4WithoutH264ForItsQualityTheTextOfAPageReadable(@TempDir Path folder) throws Exception {
        for (boolean x264 : List.of(false, true)) {
            Path build = Files.createDirectories(folder.resolve(x264 ? "x264" : "lgpl"));
            standIn(build, "' E mp4             MP4'", x264 ? "' V....D libx264   H.264'" : "' V....D mpeg4   MPEG-4 part 2'", false);
            Ffmpeg ffmpeg = Ffmpeg.in(build.toString()).orElseThrow();
            assertEquals(x264, ffmpeg.writesH264());
            try (Film film = new Film()) {
                film.add(frame(0xff0000, 1_000));
                film.end(1_000);
                ffmpeg.write(film, MovieFormat.MP4, build.resolve("demo.mp4"));
            }
            List<String> arguments = Files.readAllLines(build.resolve("arguments.txt"));
            assertEquals(!x264, arguments.contains("-q:v"), "x264's own defaults kept: " + arguments);
        }
    }

    @Test
    void convertsAMovieFileToAnotherFormatAGifWithItsOwnColours(@TempDir Path folder) throws Exception {
        standIn(folder, "' E mp4  MP4' ' E gif  GIF'", "' V....D gif  GIF' ' V....D mpeg4  MPEG-4 part 2'", false);
        Ffmpeg ffmpeg = Ffmpeg.in(folder.toString()).orElseThrow();
        assertEquals(Set.of(MovieFormat.MP4, MovieFormat.GIF), ffmpeg.conversions(), "a GIF too, with GIF's encoder");
        Path in = Files.writeString(folder.resolve("in.mp4"), "mp4");
        Path out = folder.resolve("out.gif");
        ffmpeg.convert(in, MovieFormat.GIF, out);
        assertEquals("movie", Files.readString(out));
        List<String> arguments = Files.readAllLines(folder.resolve("arguments.txt"));
        assertEquals(in.toString(), arguments.get(arguments.indexOf("-i") + 1));
        assertTrue(arguments.get(arguments.indexOf("-vf") + 1).contains("palettegen"), arguments.toString());
        assertEquals(List.of("-f", "gif", out.toString()), arguments.subList(arguments.size() - 3, arguments.size()));
        ffmpeg.convert(in, MovieFormat.MP4, folder.resolve("out.mp4"));
        assertTrue(Files.readAllLines(folder.resolve("arguments.txt")).contains("-q:v"), "an MP4 as a demo's is written");
    }

    @Test
    void doesNotWaitForAProgramThatNeverAnswers(@TempDir Path folder) throws Exception {
        Path program = folder.resolve("ffmpeg");
        Files.writeString(program, "#!/bin/sh\nexec sleep 60\n");
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));
        long start = System.nanoTime();
        assertThrows(java.io.IOException.class, () -> new Ffmpeg(program).version());
        assertTrue(System.nanoTime() - start < java.time.Duration.ofSeconds(20).toNanos());
    }

    @Test
    void saysWhyItCouldNotWrite(@TempDir Path folder) throws Exception {
        standIn(folder, "", "", true);
        Ffmpeg ffmpeg = Ffmpeg.in(folder.toString()).orElseThrow();
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            film.end(1_000);
            Exception failure = assertThrows(java.io.IOException.class, () -> ffmpeg.write(film, MovieFormat.MP4, folder.resolve("demo.mp4")));
            assertTrue(failure.getMessage().contains("Unknown encoder"), failure.getMessage());
        }
    }

    /**
     * With a real FFmpeg, when the run names one ({@code -Djtests.ffmpeg=/path/to/ffmpeg}): a film of a minute, a frame
     * of another size among them, written as MP4 and as WebM, each a file its container's header opens.
     */
    @Test
    @org.junit.jupiter.api.condition.EnabledIfSystemProperty(named = "jtests.ffmpeg", matches = ".+")
    void writesAFilmWithARealFfmpeg(@TempDir Path folder) throws Exception {
        Ffmpeg ffmpeg = new Ffmpeg(Path.of(System.getProperty("jtests.ffmpeg")));
        assertTrue(ffmpeg.version().startsWith("ffmpeg version "));
        try (Film film = new Film()) {
            for (int i = 0; i < 600; i++) film.add(frame(i % 2 == 0 ? 0x336699 : 0xffffff, 1_000 + i * 100L));
            film.add(new org.jtools.jtests.core.port.Browser.Frame(jpeg(65, 47), 61_000));
            film.end(62_000);
            for (MovieFormat format : ffmpeg.formats()) {
                Path out = folder.resolve("demo." + format.extension());
                long start = System.nanoTime();
                ffmpeg.write(film, format, out);
                byte[] head = java.util.Arrays.copyOf(Files.readAllBytes(out), 8);
                System.out.printf("%s: %d bytes in %d ms%n", format, Files.size(out), (System.nanoTime() - start) / 1_000_000);
                if (format == MovieFormat.MP4) assertEquals("ftyp", new String(head, 4, 4, java.nio.charset.StandardCharsets.US_ASCII));
                else assertEquals(0x1A45DFA3, java.nio.ByteBuffer.wrap(head).getInt(), "WebM's EBML header");
            }
        }
    }

    private static byte[] jpeg(int width, int height) throws Exception {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(width, height, java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "jpg", out);
        return out.toByteArray();
    }
}
