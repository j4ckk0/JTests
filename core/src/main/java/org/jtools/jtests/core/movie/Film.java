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
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.jtools.jtests.core.port.Browser;

/**
 * A demo's frames as the browser painted them, kept in a temporary folder of their own until the movie is written —
 * never in memory, never in the workspace — then deleted. A film lasts {@link #LONGEST} at most: the frames after it
 * are dropped.
 */
public final class Film implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(Film.class.getName());
    /** The longest film kept: about a gigabyte of frames at most, at ten a second. */
    public static final Duration LONGEST = Duration.ofMinutes(20);
    /** How long the last frame is shown at least: the demo's end, for the eye to take in. */
    static final Duration LAST_HELD = Duration.ofSeconds(2);

    /** A frame kept: its picture's file, and when the page showed it, in milliseconds since the epoch. */
    public record Shot(Path jpeg, long millis) {}

    private final Path folder;
    private final List<Shot> shots = new ArrayList<>();
    private boolean cut;
    private long ended = -1;

    public Film() throws IOException {
        folder = Files.createTempDirectory("jtests-film-");
    }

    /** Keeps a frame: none after the film's end, past its longest, or painted before the last one kept. */
    public synchronized void add(Browser.Frame frame) {
        if (ended >= 0) return;
        if (!shots.isEmpty()) {
            if (frame.millis() <= shots.getLast().millis()) return;
            if (frame.millis() - shots.getFirst().millis() > LONGEST.toMillis()) {
                cut = true;
                return;
            }
        }
        Path file = folder.resolve(String.format("%06d.jpg", shots.size()));
        try {
            Files.write(file, frame.jpeg());
            shots.add(new Shot(file, frame.millis()));
        } catch (IOException failed) {
            LOG.log(Level.WARNING, "a frame of the film could not be kept", failed);
        }
    }

    /** Ends the film at {@code millis}: its last frame shown until then, {@link #LAST_HELD} at least. */
    public synchronized void end(long millis) {
        if (ended >= 0) return;
        long last = shots.isEmpty() ? millis : shots.getLast().millis();
        long longest = shots.isEmpty() ? millis : shots.getFirst().millis() + LONGEST.toMillis();
        ended = Math.max(Math.min(millis, longest), last + LAST_HELD.toMillis());
    }

    public synchronized List<Shot> shots() { return List.copyOf(shots); }

    /** When the film ends, its last frame shown until then; -1 while it goes on. */
    public synchronized long ended() { return ended; }

    /** Whether frames were dropped, the film longer than {@link #LONGEST}. */
    public synchronized boolean cut() { return cut; }

    /** The frames deleted, with their folder. */
    @Override
    public void close() {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path each : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(each);
        } catch (IOException failed) {
            LOG.log(Level.WARNING, "the film's frames could not all be deleted from " + folder, failed);
        }
    }
}
