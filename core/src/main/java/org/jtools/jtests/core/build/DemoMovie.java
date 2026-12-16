package org.jtools.jtests.core.build;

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

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.movie.Ffmpeg;
import org.jtools.jtests.core.movie.Film;
import org.jtools.jtests.core.movie.GifWriter;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;

/**
 * A demo filmed from its start, then written as a movie into the exports folder: the film ends with the demo — over,
 * stopped, or another begun —, the movie is written on a thread of its own, and the state is published once it is.
 * It shares {@link BuildSession}'s lock: its methods are called under it.
 */
final class DemoMovie {
    private static final Logger LOG = Logger.getLogger(DemoMovie.class.getName());
    /** A movie's file: the test's class name, "demo", when it began; nothing else is served from the exports folder. */
    private static final Pattern FILE = Pattern.compile("[A-Za-z][A-Za-z0-9_]{0,63}-demo-\\d{8}-\\d{6}\\.(gif|mp4|webm)");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    private final Object lock;
    private final Supplier<BuildState> publish;
    private final Clock clock;
    private final ExecutorService writer = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("jtests-movie").daemon().factory());
    private Film film;
    private Browser filmedBy;
    private MovieFormat format;
    private Ffmpeg ffmpeg;
    private Path out;
    private BuildState.MovieState state;
    /** The film being written, and where: deleted, part written and frames, when the program ends before it is. */
    private volatile Film writing;
    private volatile Path writingTo;
    /** How long the program's end waits for a movie being written. */
    private static final java.time.Duration LAST_WRITE = java.time.Duration.ofSeconds(10);

    DemoMovie(Object lock, Supplier<BuildState> publish, Clock clock) {
        this.lock = lock;
        this.publish = publish;
        this.clock = clock;
    }

    /** The formats a movie may be written as with that FFmpeg, the one in use: a GIF always, MP4 and WebM when it writes them. */
    static List<MovieFormat> formats(Optional<Ffmpeg> ffmpeg) {
        List<MovieFormat> formats = new ArrayList<>(List.of(MovieFormat.GIF));
        ffmpeg.ifPresent(found -> formats.addAll(found.formats()));
        return formats;
    }

    /** That FFmpeg, the one in use, when it writes {@code format}; none for a GIF, refused when there is none that does. */
    static Optional<Ffmpeg> writerOf(MovieFormat format, Optional<Ffmpeg> ffmpeg) {
        if (format == MovieFormat.GIF) return Optional.empty();
        Ffmpeg found = ffmpeg.orElseThrow(() -> new JTestsException(Said.of("movie.noFfmpeg", format.extension().toUpperCase())));
        if (!found.formats().contains(format)) throw new JTestsException(Said.of("movie.notWritable", format.extension().toUpperCase(), found.program().toString()));
        return Optional.of(found);
    }

    /** Films {@code browser}'s page for a movie of {@code test} as {@code format}, written into {@code folder}, {@code ffmpeg} writing it unless a GIF. */
    void start(Browser browser, String test, MovieFormat format, Optional<Ffmpeg> ffmpeg, Path folder) throws BrowserException {
        finish();
        try {
            Files.createDirectories(folder);
            film = new Film();
        } catch (IOException failed) {
            throw new JTestsException(Said.of("movie.notWritten", failed.getMessage()));
        }
        try {
            browser.startFilming(film::add);
        } catch (BrowserException failed) {
            film.close();
            film = null;
            throw failed;
        }
        filmedBy = browser;
        this.format = format;
        this.ffmpeg = ffmpeg.orElse(null);
        out = folder.resolve(test + "-demo-" + LocalDateTime.now(clock).format(WHEN) + "." + format.extension());
        state = new BuildState.MovieState(BuildState.MovieState.Status.FILMING, format.extension(), out.getFileName().toString(), 0, null, false);
        LOG.info(() -> "filming the demo of " + test + " as " + format);
    }

    /** Ends the film, if one is under way, and writes its movie on the movie's own thread. */
    void finish() {
        if (film == null) return;
        filmedBy.stopFilming();
        film.end(clock.millis());
        Film ended = film;
        MovieFormat written = format;
        Ffmpeg writingWith = ffmpeg;
        Path file = out;
        film = null;
        filmedBy = null;
        state = new BuildState.MovieState(BuildState.MovieState.Status.WRITING, written.extension(), file.getFileName().toString(), 0, null, ended.cut());
        this.writing = ended;
        writingTo = file;
        writer.execute(() -> write(ended, written, writingWith, file));
    }

    private void write(Film ended, MovieFormat written, Ffmpeg with, Path file) {
        BuildState.MovieState done;
        try (ended) {
            if (ended.shots().isEmpty()) throw new IOException("the browser painted no frame");
            if (written == MovieFormat.GIF) GifWriter.write(ended, file);
            else with.write(ended, written, file);
            done = new BuildState.MovieState(BuildState.MovieState.Status.WRITTEN, written.extension(), file.getFileName().toString(), Files.size(file), null, ended.cut());
            LOG.info(() -> "demo movie written: " + file);
        } catch (IOException | RuntimeException failed) {
            LOG.log(Level.WARNING, "the demo's movie could not be written", failed);
            try {
                Files.deleteIfExists(file);
            } catch (IOException ignored) {
                // a part written stays: the exports folder is the user's
            }
            done = new BuildState.MovieState(BuildState.MovieState.Status.FAILED, written.extension(), file.getFileName().toString(), 0,
                    Said.of("movie.notWritten", String.valueOf(failed.getMessage())), ended.cut());
        }
        this.writing = null;
        writingTo = null;
        synchronized (lock) {
            // a newer film's state is not overwritten by the older movie's
            if (state != null && state.fileName().equals(file.getFileName().toString())) state = done;
            publish.get();
        }
    }

    /**
     * The program's end, without the session's lock: a film under way dropped with its frames — the browser closes —,
     * a movie being written given {@link #LAST_WRITE} to end, else its part written and its frames deleted.
     */
    void close() {
        Film filming = film;
        film = null;
        if (filming != null) filming.close();
        writer.shutdown();
        try {
            if (writer.awaitTermination(LAST_WRITE.toMillis(), java.util.concurrent.TimeUnit.MILLISECONDS)) return;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
        writer.shutdownNow();
        Film left = writing;
        Path part = writingTo;
        if (left != null) left.close();
        try {
            if (part != null) Files.deleteIfExists(part);
        } catch (IOException ignored) {
            // the part written stays in the exports folder
        }
    }

    /** What the page shows of the movie; null when there is none, or it was put away. */
    BuildState.MovieState state() { return state; }

    /** The movie's line put away once written or failed; one being filmed or written stays. */
    void forget() {
        if (state != null && (state.status() == BuildState.MovieState.Status.WRITTEN || state.status() == BuildState.MovieState.Status.FAILED)) state = null;
    }

    /** A movie written into {@code folder}, by its file's name, to download it: refused for any other name. */
    static Path file(Path folder, String name) {
        if (name == null || !FILE.matcher(name).matches()) throw new JTestsException(Said.of("movie.notAMovie", String.valueOf(name)));
        Path file = folder.resolve(name);
        if (!Files.isRegularFile(file)) throw new JTestsException(Said.of("movie.notThere", name));
        return file;
    }
}
