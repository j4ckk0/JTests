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

import java.io.ByteArrayOutputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.integrated.TestPacks;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;
import org.tukaani.xz.LZMA2Options;
import org.tukaani.xz.XZOutputStream;

import com.sun.net.httpserver.HttpServer;

/** Against stand-ins and a server of the test's own: the computer's own FFmpeg, and the internet, are not used. */
@EnabledOnOs(OS.LINUX)
class FfmpegChoiceTest {

    /** A program that answers {@code -version} as an FFmpeg does, or as another program does. */
    private static final byte[] FFMPEG = """
            #!/bin/sh
            [ "$2" = -version ] && echo "ffmpeg version 9.9-test Copyright (c) the FFmpeg developers"
            """.getBytes(StandardCharsets.UTF_8);
    private static final byte[] NOT_FFMPEG = "#!/bin/sh\necho 'something else 1.0'\n".getBytes(StandardCharsets.UTF_8);
    private static final byte[] LICENCE = "GNU LESSER GENERAL PUBLIC LICENSE\n".getBytes(StandardCharsets.UTF_8);

    private HttpServer server;

    @AfterEach
    void stop() {
        if (server != null) server.stop(0);
    }

    private static Path program(Path folder, byte[] script) throws Exception {
        Files.createDirectories(folder);
        Path program = folder.resolve("ffmpeg");
        Files.write(program, script);
        Files.setPosixFilePermissions(program, PosixFilePermissions.fromString("rwxr-xr-x"));
        return program;
    }

    @Test
    void usesTheFfmpegChosenThenTheOneDownloadedThenThePaths(@TempDir Path data, @TempDir Path elsewhere) throws Exception {
        Ffmpeg ofPath = new Ffmpeg(program(elsewhere.resolve("path"), FFMPEG));
        FfmpegChoice choice = new FfmpegChoice(data, () -> Optional.of(ofPath));
        choice.releases = List.of(new FfmpegRelease(TestPacks.here(), "ffmpeg-test-linux64-lgpl.tar.xz", "", 1));
        assertEquals(FfmpegChoice.Source.PATH, choice.inUse().orElseThrow().source());

        Path downloaded = program(data.resolve("ffmpeg-test-linux64-lgpl"), FFMPEG);
        assertEquals(FfmpegChoice.Source.DOWNLOADED, choice.inUse().orElseThrow().source());
        assertEquals(downloaded, choice.inUse().orElseThrow().ffmpeg().program());

        // the folder holding it is enough, or its bin/
        Path chosen = program(elsewhere.resolve("mine/bin"), FFMPEG);
        assertEquals(FfmpegChoice.Source.CHOSEN, choice.choose(elsewhere.resolve("mine").toString()).orElseThrow().source());
        assertEquals(chosen, choice.inUse().orElseThrow().ffmpeg().program());
        assertEquals(Optional.of(chosen), new FfmpegChoice(data, Optional::empty).chosen(), "kept for the next run");

        Files.delete(chosen);
        assertEquals(FfmpegChoice.Source.DOWNLOADED, choice.inUse().orElseThrow().source(), "a program chosen, gone since, is passed over");
        assertEquals(Optional.of(chosen), choice.chosen(), "and still said");
        assertEquals(FfmpegChoice.Source.DOWNLOADED, choice.choose(" ").orElseThrow().source(), "a blank path: back to the others");
        assertTrue(choice.chosen().isEmpty());
    }

    @Test
    void runsNoFileButAnFfmpegThatAnswersAsOne(@TempDir Path data, @TempDir Path elsewhere) throws Exception {
        FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
        Path other = elsewhere.resolve("tool");
        Files.write(other, FFMPEG);
        Files.setPosixFilePermissions(other, PosixFilePermissions.fromString("rwxr-xr-x"));
        assertEquals("movie.ffmpegNotThere", assertThrows(JTestsException.class, () -> choice.choose(other.toString())).said().key(),
                "a file of another name is not run");
        assertEquals("movie.ffmpegNotThere", assertThrows(JTestsException.class, () -> choice.choose(elsewhere.resolve("none").toString())).said().key());
        Path impostor = program(elsewhere.resolve("impostor"), NOT_FFMPEG);
        assertEquals("movie.ffmpegNotFfmpeg", assertThrows(JTestsException.class, () -> choice.choose(impostor.toString())).said().key());
        assertTrue(choice.chosen().isEmpty());
        assertTrue(choice.inUse().isEmpty());
    }

    /** The build's archive as BtbN lays it out: its folder, bin/ with the programs, its licence, its docs. */
    private static Map<String, Object> build(String name) {
        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put(name + "/", TestPacks.FOLDER);
        entries.put(name + "/LICENSE.txt", LICENCE);
        entries.put(name + "/bin/ffmpeg", FFMPEG);
        entries.put(name + "/bin/ffprobe", FFMPEG);
        entries.put(name + "/doc/ffmpeg.html", "<html></html>".getBytes(StandardCharsets.UTF_8));
        return entries;
    }

    private static byte[] tarXz(Map<String, Object> entries) throws Exception {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (OutputStream xz = new XZOutputStream(bytes, new LZMA2Options())) {
            TestPacks.tar(entries, xz);
        }
        return bytes.toByteArray();
    }

    /** Serves {@code archive} at /{name}, written after {@code held} opens when it is given, and says how often it was asked. */
    private String serve(String name, byte[] archive, CountDownLatch held) throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/" + name, exchange -> {
            exchange.sendResponseHeaders(200, archive.length);
            try (OutputStream out = exchange.getResponseBody()) {
                if (held != null) {
                    out.write(archive, 0, 1 << 16);
                    out.flush();
                    try {
                        held.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                    }
                    out.write(archive, 1 << 16, archive.length - (1 << 16));
                } else {
                    out.write(archive);
                }
            } catch (java.io.IOException closed) {
                // the download was cancelled
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/" + name;
    }

    private static FfmpegChoice.Download ended(FfmpegChoice choice) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (choice.download().running() && System.nanoTime() < deadline) Thread.sleep(20);
        return choice.download();
    }

    @Test
    void downloadsTheBuildAndKeepsItsProgramAndItsLicenceOnly(@TempDir Path data) throws Exception {
        for (String archive : List.of("ffmpeg-test-linux64-lgpl.tar.xz", "ffmpeg-test-win64-lgpl.zip")) {
            String name = archive.replaceFirst("\\.(tar\\.xz|zip)$", "");
            byte[] bytes;
            if (archive.endsWith(".zip")) {
                Path zip = TestPacks.zip(build(name), Files.createTempFile(data, "build", ".zip"));
                bytes = Files.readAllBytes(zip);
                Files.delete(zip);
            } else {
                bytes = tarXz(build(name));
            }
            FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
            String url = serve(archive, bytes, null);
            choice.releases = List.of(new FfmpegRelease(TestPacks.here(), archive, TestPacks.sha256(bytes), bytes.length));
            choice.source = release -> url;
            choice.startDownload();
            FfmpegChoice.Download done = ended(choice);
            assertEquals(FfmpegChoice.Status.DONE, done.status(), archive + ": " + done.failure());
            FfmpegChoice.InUse inUse = choice.inUse().orElseThrow();
            assertEquals(FfmpegChoice.Source.DOWNLOADED, inUse.source());
            assertEquals(data.resolve(name).resolve("ffmpeg"), inUse.ffmpeg().program());
            assertTrue(Files.isExecutable(inUse.ffmpeg().program()), "made executable, a zip says nothing of it");
            try (Stream<Path> kept = Files.list(data.resolve(name))) {
                assertEquals(List.of("LICENSE.txt", "ffmpeg"), kept.map(each -> each.getFileName().toString()).sorted().toList());
            }
            assertFalse(Files.exists(data.resolve(".downloading")), "the archive deleted once unpacked");
            choice.close();
            server.stop(0);
        }
    }

    @Test
    void takesNoOtherArchiveThanTheBuildPinned(@TempDir Path data) throws Exception {
        byte[] bytes = tarXz(build("ffmpeg-test-linux64-lgpl"));
        FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
        String url = serve("ffmpeg-test-linux64-lgpl.tar.xz", bytes, null);
        choice.releases = List.of(new FfmpegRelease(TestPacks.here(), "ffmpeg-test-linux64-lgpl.tar.xz", TestPacks.sha256(new byte[] {1}), bytes.length));
        choice.source = release -> url;
        choice.startDownload();
        FfmpegChoice.Download failed = ended(choice);
        assertEquals(FfmpegChoice.Status.FAILED, failed.status());
        assertEquals("movie.ffmpegNotTheBuild", failed.failure().key());
        assertTrue(choice.inUse().isEmpty());
        try (Stream<Path> left = Files.list(data)) {
            assertEquals(List.of(), left.toList(), "nothing of it kept");
        }
    }

    @Test
    void stopsADownloadWhenCancelledAndKeepsNothingOfIt(@TempDir Path data) throws Exception {
        byte[] bytes = new byte[1 << 18];
        new java.util.Random(7).nextBytes(bytes);
        CountDownLatch held = new CountDownLatch(1);
        FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
        String url = serve("ffmpeg-test-linux64-lgpl.tar.xz", bytes, held);
        choice.releases = List.of(new FfmpegRelease(TestPacks.here(), "ffmpeg-test-linux64-lgpl.tar.xz", TestPacks.sha256(bytes), bytes.length));
        choice.source = release -> url;
        choice.startDownload();
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (choice.download().done() == 0 && System.nanoTime() < deadline) Thread.sleep(10);
        assertEquals("movie.ffmpegDownloading", assertThrows(JTestsException.class, choice::startDownload).said().key(), "one at a time");
        // the server sends nothing more: Cancel does not wait for it
        choice.cancelDownload();
        assertEquals(FfmpegChoice.Status.CANCELLED, ended(choice).status());
        held.countDown();
        try (Stream<Path> left = Files.list(data)) {
            assertEquals(List.of(), left.toList());
        }
    }

    @Test
    void theProgramsEndStopsADownloadAndLeavesNothingOfIt(@TempDir Path data) throws Exception {
        byte[] bytes = new byte[1 << 18];
        new java.util.Random(11).nextBytes(bytes);
        CountDownLatch held = new CountDownLatch(1);
        FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
        String url = serve("ffmpeg-test-linux64-lgpl.tar.xz", bytes, held);
        choice.releases = List.of(new FfmpegRelease(TestPacks.here(), "ffmpeg-test-linux64-lgpl.tar.xz", TestPacks.sha256(bytes), bytes.length));
        choice.source = release -> url;
        choice.startDownload();
        long deadline = System.nanoTime() + Duration.ofSeconds(10).toNanos();
        while (choice.download().done() == 0 && System.nanoTime() < deadline) Thread.sleep(10);
        assertTrue(Files.exists(data.resolve(".downloading")), "a download under way");
        // the server sends nothing more: close returns once the download's thread has deleted its files
        choice.close();
        try (Stream<Path> left = Files.list(data)) {
            assertEquals(List.of(), left.toList());
        } finally {
            held.countDown();
        }
    }

    @Test
    void downloadsNothingOverPlainHttpButFromThisComputer(@TempDir Path data) throws Exception {
        FfmpegChoice choice = new FfmpegChoice(data, Optional::empty);
        choice.releases = List.of(new FfmpegRelease(TestPacks.here(), "ffmpeg-test-linux64-lgpl.tar.xz", "", 10));
        choice.source = release -> "http://example.com/ffmpeg.tar.xz";
        choice.startDownload();
        assertEquals("movie.ffmpegNotHttps", ended(choice).failure().key());
    }

    @Test
    void pinsABuildForEachPlatformJTestsRunsOn() {
        assertEquals(List.of("linux", "windows"), FfmpegRelease.PINNED.stream().map(FfmpegRelease::platform).toList());
        for (FfmpegRelease release : FfmpegRelease.PINNED) {
            assertTrue(release.sha256().matches("[0-9a-f]{64}"));
            assertTrue(release.url().startsWith("https://github.com/BtbN/FFmpeg-Builds/releases/download/" + FfmpegRelease.TAG + "/"));
            assertTrue(release.archive().contains("-lgpl-"), "the LGPL build: no GPL-only library");
            assertEquals(release.platform().equals(Platform.WINDOWS_X64.id()) ? "ffmpeg.exe" : "ffmpeg", release.program());
        }
    }
}
