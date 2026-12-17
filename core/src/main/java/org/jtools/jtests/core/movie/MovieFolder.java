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

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The demos' movies in the exports folder: listed newest first, deleted, and written again in another format by the
 * user's FFmpeg. Only a file named as a demo's movie is ever read, served or deleted; a movie is written under a name
 * of its own first ({@link #part}), so that a file listed is always whole.
 */
public final class MovieFolder implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(MovieFolder.class.getName());
    /** A movie's file: the test's class name, "demo", when it began; no other file of the exports folder is a movie's. */
    private static final Pattern FILE = Pattern.compile("([A-Za-z][A-Za-z0-9_]{0,63})-demo-(\\d{8}-\\d{6})\\.(gif|mp4|webm)");
    private static final DateTimeFormatter WHEN = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");

    /** A movie written: its file's name, its test, when its demo began, its format and size in bytes. */
    public record Movie(String fileName, String test, Instant when, MovieFormat format, long size) {}

    /** A movie written again in another format: from which file to which, and how it went. */
    public record Conversion(String from, String to, Status status, Said failure) {
        public enum Status { CONVERTING, DONE, FAILED }
    }

    private final Path folder;
    private final ExecutorService converter = Executors.newSingleThreadExecutor(Thread.ofPlatform().name("jtests-convert").daemon().factory());
    private volatile Conversion conversion;

    public MovieFolder(Path folder) {
        this.folder = folder;
    }

    /** The name of the movie of {@code test}'s demo begun {@code when}, in {@code format}. */
    public static String fileName(String test, LocalDateTime when, MovieFormat format) {
        return test + "-demo-" + when.format(WHEN) + "." + format.extension();
    }

    /** Where a movie is written before it is whole: a name no movie has, moved to {@code file} once written. */
    public static Path part(Path file) {
        return file.resolveSibling(file.getFileName() + ".part");
    }

    /** The part written moved to its movie's name, at once where the disk allows it. */
    public static void whole(Path part, Path file) throws IOException {
        try {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException notAtOnce) {
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    /** The movies written, newest first; none when the folder is not there yet. */
    public List<Movie> list() {
        List<Movie> movies = new ArrayList<>();
        if (!Files.isDirectory(folder)) return movies;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder)) {
            for (Path file : files) {
                Matcher name = FILE.matcher(file.getFileName().toString());
                if (!name.matches() || !Files.isRegularFile(file)) continue;
                Instant when = LocalDateTime.parse(name.group(2), WHEN).atZone(ZoneId.systemDefault()).toInstant();
                movies.add(new Movie(name.group(0), name.group(1), when, MovieFormat.named(name.group(3)), Files.size(file)));
            }
        } catch (IOException unread) {
            throw new JTestsException(Said.of("demos.notListed", String.valueOf(unread.getMessage())));
        }
        movies.sort(Comparator.comparing(Movie::when).reversed().thenComparing(Movie::fileName));
        return movies;
    }

    /** A movie written, by its file's name: refused for any other name. */
    public Path file(String name) {
        if (name == null || !FILE.matcher(name).matches()) throw new JTestsException(Said.of("movie.notAMovie", String.valueOf(name)));
        Path file = folder.resolve(name);
        if (!Files.isRegularFile(file)) throw new JTestsException(Said.of("movie.notThere", name));
        return file;
    }

    /** Deletes a movie written: refused while it is being converted, or written from. */
    public void delete(String name) {
        Path file = file(name);
        Conversion now = conversion;
        if (now != null && now.status() == Conversion.Status.CONVERTING && (now.from().equals(name) || now.to().equals(name))) {
            throw new JTestsException(Said.of("demos.beingConverted", name));
        }
        try {
            Files.delete(file);
            LOG.info(() -> "demo movie deleted: " + file);
        } catch (IOException failed) {
            throw new JTestsException(Said.of("demos.notDeleted", name, String.valueOf(failed.getMessage())));
        }
    }

    /** The last conversion asked, under way or ended; null for none. */
    public Conversion conversion() { return conversion; }

    /**
     * Writes the movie {@code name} again as {@code format}, beside it, by {@code ffmpeg} on a thread of its own: one at
     * a time, never over a movie already there.
     */
    public synchronized Conversion convert(String name, MovieFormat format, Ffmpeg ffmpeg) {
        Path from = file(name);
        if (format == null) throw new JTestsException(Said.of("demos.whichFormat"));
        Conversion now = conversion;
        if (now != null && now.status() == Conversion.Status.CONVERTING) throw new JTestsException(Said.of("demos.converting", now.from()));
        if (name.endsWith("." + format.extension())) throw new JTestsException(Said.of("demos.sameFormat", name));
        String toName = name.substring(0, name.lastIndexOf('.') + 1) + format.extension();
        Path to = folder.resolve(toName);
        if (Files.exists(to)) throw new JTestsException(Said.of("demos.alreadyThere", toName));
        if (!ffmpeg.conversions().contains(format)) {
            throw new JTestsException(Said.of("movie.notWritable", format.extension().toUpperCase(Locale.ROOT), ffmpeg.program().toString()));
        }
        conversion = new Conversion(name, toName, Conversion.Status.CONVERTING, null);
        converter.execute(() -> {
            Path part = part(to);
            try {
                ffmpeg.convert(from, format, part);
                whole(part, to);
                conversion = new Conversion(name, toName, Conversion.Status.DONE, null);
                LOG.info(() -> "demo movie converted: " + to);
            } catch (IOException | RuntimeException failed) {
                LOG.log(Level.WARNING, "the demo's movie could not be converted", failed);
                try {
                    Files.deleteIfExists(part);
                } catch (IOException ignored) {
                    // a part written stays: the exports folder is the user's
                }
                conversion = new Conversion(name, toName, Conversion.Status.FAILED, Said.of("demos.notConverted", name, String.valueOf(failed.getMessage())));
            }
        });
        return conversion;
    }

    /** The program's end: a conversion under way is stopped, its part written deleted. */
    @Override
    public void close() {
        converter.shutdownNow();
        try {
            // the interrupted thread kills FFmpeg and deletes the part: waited for, the program ending at once otherwise
            converter.awaitTermination(2, TimeUnit.SECONDS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }
}
