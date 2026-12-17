package org.jtools.jtests.core.movie;

/*-
 * #%L
 * JTests core
 * %%
 * Copyright (C) 2026 jtools.org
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

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Duration;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.ThisComputer;
import org.jtools.jtests.core.Versions;
import org.jtools.jtests.core.integrated.ArchiveIn;
import org.tukaani.xz.XZInputStream;

/**
 * Which FFmpeg writes and converts the demos' movies, first found of: the program the user chose, the build JTests
 * downloaded on their request ({@link FfmpegRelease}), the ffmpeg of their PATH. JTests' data folder for it
 * ({@code ~/.jtests/ffmpeg}) keeps the path chosen and the build downloaded — its program and its licence, unmodified,
 * nothing else of the archive. A download is taken only when its SHA-256 is the pinned one, over HTTPS only (a test's
 * server on this computer alone over HTTP), and only once the program it holds answers as an FFmpeg does here.
 */
public final class FfmpegChoice implements AutoCloseable {

    /** Where the FFmpeg in use comes from. */
    public enum Source { CHOSEN, DOWNLOADED, PATH }

    /** The FFmpeg that writes the movies, and where it comes from. */
    public record InUse(Ffmpeg ffmpeg, Source source) {}

    /** Where a download is. */
    public enum Status { IDLE, DOWNLOADING, UNPACKING, DONE, FAILED, CANCELLED }

    /** A download as the page shows it: how far — {@code done} bytes of {@code total} —, and why it failed. */
    public record Download(Status status, long done, long total, Said failure) {
        static final Download IDLE = new Download(Status.IDLE, 0, 0, null);

        public boolean running() { return status == Status.DOWNLOADING || status == Status.UNPACKING; }
    }

    /** Where to get an FFmpeg of one's own: FFmpeg's download page, which names builds for each system. */
    public static final String WHERE_TO_GET = "https://ffmpeg.org/download.html";

    private static final String CHOSEN = "chosen-path.txt";
    /** Where a download is written and unpacked before it is checked; deleted once it ends, done or not. */
    private static final String DOWNLOADING = ".downloading";
    /** The room the program takes unpacked, beyond its archive: some 146 MB on Linux, 138 MB on Windows. */
    private static final long UNPACKED = 200L << 20;
    private static final Duration CONNECT = Duration.ofSeconds(30);
    private static final Logger LOG = Logger.getLogger(FfmpegChoice.class.getName());

    private final Path folder;
    private final Supplier<Optional<Ffmpeg>> onPath;
    private final ExecutorService worker = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("jtests-ffmpeg-download").factory());
    private final HttpClient client = HttpClient.newBuilder().followRedirects(HttpClient.Redirect.NORMAL).connectTimeout(CONNECT).build();
    private volatile Download download = Download.IDLE;
    private volatile boolean cancelAsked;
    /** The download under way: interrupted on Cancel, a server that stopped sending waited for no longer. */
    private volatile java.util.concurrent.Future<?> running;
    /** The builds downloaded: the pinned ones, or a test's. */
    volatile List<FfmpegRelease> releases = FfmpegRelease.PINNED;
    /** Where a build's archive is downloaded from: its GitHub release, or a test's server. */
    volatile Function<FfmpegRelease, String> source = FfmpegRelease::url;

    /** @param folder JTests' data folder for FFmpeg, {@code ~/.jtests/ffmpeg} */
    public FfmpegChoice(Path folder) {
        this(folder, Ffmpeg::onPath);
    }

    FfmpegChoice(Path folder, Supplier<Optional<Ffmpeg>> onPath) {
        this.folder = folder;
        this.onPath = onPath;
    }

    /** The FFmpeg that writes the movies now; none when this computer has none. */
    public Optional<InUse> inUse() {
        Optional<Path> chosen = chosen().filter(FfmpegChoice::runnable);
        if (chosen.isPresent()) return Optional.of(new InUse(new Ffmpeg(chosen.get()), Source.CHOSEN));
        Optional<Path> downloaded = downloaded();
        if (downloaded.isPresent()) return Optional.of(new InUse(new Ffmpeg(downloaded.get()), Source.DOWNLOADED));
        return onPath.get().map(found -> new InUse(found, Source.PATH));
    }

    /** The program the user chose, even gone since; none when they chose none. */
    public Optional<Path> chosen() {
        Path file = folder.resolve(CHOSEN);
        try {
            if (!Files.isRegularFile(file)) return Optional.empty();
            String path = Files.readString(file).strip();
            return path.isEmpty() ? Optional.empty() : Optional.of(Path.of(path));
        } catch (IOException | InvalidPathException unreadable) {
            return Optional.empty();
        }
    }

    /** The build JTests downloaded for this platform; none when it has not. */
    Optional<Path> downloaded() {
        return downloadable().map(release -> folder.resolve(release.name()).resolve(release.program())).filter(FfmpegChoice::runnable);
    }

    /** The build JTests downloads here; none on a platform it has none for. */
    public Optional<FfmpegRelease> downloadable() { return FfmpegRelease.forThisPlatform(releases); }

    /**
     * Uses the FFmpeg at {@code path} — its program, or the folder holding it or its {@code bin} —, once it answered as
     * an FFmpeg does; a blank path goes back to the build downloaded, or the PATH's.
     */
    public synchronized Optional<InUse> choose(String path) {
        Path file = folder.resolve(CHOSEN);
        try {
            if (path == null || path.isBlank()) {
                Files.deleteIfExists(file);
                return inUse();
            }
            Path program = programAt(path.strip());
            try {
                new Ffmpeg(program).version();
            } catch (IOException notFfmpeg) {
                throw new JTestsException(Said.of("movie.ffmpegNotFfmpeg", program.toString()));
            }
            Files.createDirectories(folder);
            Files.writeString(file, program.toString());
        } catch (IOException unsaved) {
            throw new JTestsException(Said.of("movie.ffmpegNotSaved", String.valueOf(unsaved.getMessage())));
        }
        return inUse();
    }

    /**
     * The program at that path, or in that folder or its {@code bin}: a file named as FFmpeg's program is on this
     * system, which may be run — JTests runs no other file a request names.
     */
    static Path programAt(String path) {
        String name = programName();
        Path given;
        try {
            given = Path.of(path).toAbsolutePath().normalize();
        } catch (InvalidPathException notAPath) {
            throw new JTestsException(Said.of("movie.ffmpegNotThere", path, name));
        }
        List<Path> candidates = Files.isDirectory(given) ? List.of(given.resolve(name), given.resolve("bin").resolve(name)) : List.of(given);
        for (Path candidate : candidates) {
            if (candidate.getFileName().toString().equalsIgnoreCase(name) && runnable(candidate)) return candidate;
        }
        throw new JTestsException(Said.of("movie.ffmpegNotThere", path, name));
    }

    private static String programName() {
        return Platform.current().map(Platform::isWindows).orElse(false) ? "ffmpeg.exe" : "ffmpeg";
    }

    private static boolean runnable(Path program) {
        return Files.isRegularFile(program) && Files.isExecutable(program);
    }

    /** The download, under way or ended. */
    public Download download() { return download; }

    /** Starts downloading the build for this platform; refused when one is under way, or there is none for it. */
    public synchronized Download startDownload() {
        if (download.running()) throw new JTestsException(Said.of("movie.ffmpegDownloading"));
        FfmpegRelease release = downloadable().orElseThrow(() -> new JTestsException(Said.of("movie.ffmpegNoBuild", WHERE_TO_GET)));
        cancelAsked = false;
        download = new Download(Status.DOWNLOADING, 0, release.size(), null);
        running = worker.submit(() -> run(release));
        return download;
    }

    /** Stops a download under way, at once, even waiting for a server; what it wrote is deleted. */
    public Download cancelDownload() {
        if (download.running()) {
            cancelAsked = true;
            java.util.concurrent.Future<?> under = running;
            if (under != null) under.cancel(true);
        }
        return download;
    }

    /** The program's end: a download under way stopped, its files deleted. */
    @Override
    public void close() {
        cancelAsked = true;
        worker.shutdownNow();
    }

    private void run(FfmpegRelease release) {
        Path work = folder.resolve(DOWNLOADING);
        Download end;
        try {
            delete(work);
            Files.createDirectories(work);
            long free = Files.getFileStore(work).getUsableSpace(), needed = release.size() + UNPACKED;
            if (free < needed) throw new JTestsException(Said.of("movie.ffmpegNoRoom", Long.toString(free >> 20), Long.toString(needed >> 20)));
            Path archive = work.resolve(release.archive());
            fetch(release, archive);
            download = new Download(Status.UNPACKING, release.size(), release.size(), null);
            Path unpacked = work.resolve(release.name());
            unpack(release, archive, unpacked);
            Files.delete(archive);
            try {
                new Ffmpeg(unpacked.resolve(release.program())).version();
            } catch (IOException doesNotRun) {
                throw new JTestsException(Said.of("movie.ffmpegDoesNotRun", release.archive()));
            }
            Path kept = folder.resolve(release.name());
            delete(kept);
            Files.move(unpacked, kept);
            end = new Download(Status.DONE, release.size(), release.size(), null);
            LOG.info(() -> "FFmpeg downloaded: " + kept.resolve(release.program()));
        } catch (IOException | RuntimeException failed) {
            // a cancel interrupts a wait for the server too, which ends in an error of its own
            if (cancelAsked) end = new Download(Status.CANCELLED, 0, release.size(), null);
            else if (failed instanceof JTestsException refused) end = new Download(Status.FAILED, 0, release.size(), refused.said());
            else end = new Download(Status.FAILED, 0, release.size(), Said.of("movie.ffmpegNotDownloaded", why(failed)));
        } finally {
            try {
                delete(work);
            } catch (IOException left) {
                LOG.warning(() -> "FFmpeg's download folder stays: " + work + " (" + left.getMessage() + ")");
            }
        }
        download = end;
    }

    private void fetch(FfmpegRelease release, Path archive) throws IOException {
        URI address = URI.create(source.apply(release));
        checkSafe(address);
        HttpRequest request = HttpRequest.newBuilder(address).header("User-Agent", "JTests/" + Versions.JTESTS).GET().build();
        HttpResponse<InputStream> response;
        try {
            response = client.send(request, HttpResponse.BodyHandlers.ofInputStream());
        } catch (IOException unreachable) {
            throw new JTestsException(Said.of("movie.ffmpegUnreachable", address.getHost(), WHERE_TO_GET));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new Cancelled();
        }
        try (InputStream in = response.body()) {
            checkSafe(response.uri());
            if (response.statusCode() != 200) {
                throw new JTestsException(Said.of("movie.ffmpegAnswered", address.getHost(), Integer.toString(response.statusCode()), WHERE_TO_GET));
            }
            MessageDigest digest = sha256();
            try (OutputStream out = Files.newOutputStream(archive)) {
                byte[] chunk = new byte[1 << 16];
                long done = 0;
                for (int read; (read = in.read(chunk)) >= 0; ) {
                    if (cancelAsked) throw new Cancelled();
                    done += read;
                    // a larger file is not the build: not written to the end of the disk
                    if (done > release.size()) throw new JTestsException(Said.of("movie.ffmpegNotTheBuild", address.getHost()));
                    out.write(chunk, 0, read);
                    digest.update(chunk, 0, read);
                    download = new Download(Status.DOWNLOADING, done, release.size(), null);
                }
            }
            if (!HexFormat.of().formatHex(digest.digest()).equals(release.sha256())) {
                throw new JTestsException(Said.of("movie.ffmpegNotTheBuild", address.getHost()));
            }
        }
    }

    /** Of the archive, the program and its licence, into that folder; nothing else is written. */
    private void unpack(FfmpegRelease release, Path archive, Path into) throws IOException {
        Files.createDirectories(into);
        String root = release.name() + "/";
        Map<String, Path> kept = Map.of(root + "bin/" + release.program(), into.resolve(release.program()),
                root + "LICENSE.txt", into.resolve("LICENSE.txt"));
        ArchiveIn.Reader reader = (entry, content) -> {
            if (cancelAsked) throw new Cancelled();
            Path target = kept.get(entry.path());
            if (target != null && entry.type() == ArchiveIn.Type.FILE) Files.copy(content, target);
        };
        try {
            if (release.isZip()) {
                ArchiveIn.readZip(archive, "", reader, (done, total) -> {});
            } else {
                try (InputStream tar = new BufferedInputStream(new XZInputStream(new BufferedInputStream(Files.newInputStream(archive), 1 << 16)), 1 << 16)) {
                    ArchiveIn.readTar(tar, reader);
                }
            }
        } catch (JTestsException damaged) {
            // the reader's words are a model pack's: this archive's sum was right, so it is not one JTests reads
            throw new IOException("the archive cannot be read: " + damaged.getMessage(), damaged);
        }
        for (Path each : kept.values()) {
            if (!Files.isRegularFile(each)) throw new IOException(release.archive() + " holds no " + each.getFileName());
        }
        if (!into.resolve(release.program()).toFile().setExecutable(true, false)) throw new IOException("ffmpeg could not be made executable");
    }

    /** An address JTests downloads from: HTTPS, or a server on this computer — a test's. */
    private static void checkSafe(URI address) {
        if ("https".equals(address.getScheme())) return;
        if ("http".equals(address.getScheme()) && ThisComputer.isHost(address.getHost())) return;
        throw new JTestsException(Said.of("movie.ffmpegNotHttps", address.toString()));
    }

    private static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException(missing);
        }
    }

    private static void delete(Path folder) throws IOException {
        if (!Files.exists(folder)) return;
        try (Stream<Path> paths = Files.walk(folder)) {
            for (Path each : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(each);
        }
    }

    private static String why(Exception failed) {
        return failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
    }

    /** How a download is told to stop between its chunks. */
    private static final class Cancelled extends RuntimeException {
        Cancelled() {
            super("cancelled", null, false, false);
        }
    }
}
