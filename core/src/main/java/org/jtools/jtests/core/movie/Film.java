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

import java.awt.Dimension;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.stream.ImageInputStream;

import org.jtools.jtests.core.port.Browser;

/**
 * A demo's frames as the browser painted them, kept in a temporary folder of their own until the movie is written —
 * never in memory, never in the workspace — then deleted. A film lasts {@link #LONGEST} at most: the frames after it
 * are dropped.
 */
public final class Film implements AutoCloseable {
    private static final Logger LOG = Logger.getLogger(Film.class.getName());
    /** The longest film kept: its frames, ten a second at most and some hundred kilobytes each, a gigabyte at most. */
    public static final Duration LONGEST = Duration.ofMinutes(20);
    /**
     * The shortest time a frame is shown: a browser paints forty frames a second while the pointer moves, which a
     * movie needs not — a frame painted sooner after the last kept takes its place, its picture the newer.
     */
    static final long SHORTEST_MS = 100;
    /** How long the last frame is shown at least: the demo's end, for the eye to take in. */
    static final Duration LAST_HELD = Duration.ofSeconds(2);

    /** A frame kept: its picture's file, when the page showed it, in milliseconds since the epoch, and its size. */
    public record Shot(Path jpeg, long millis, int width, int height) {}

    /** Frames' folders left by a JTests that did not end: deleted once that old — a film under way adds a frame a second at least. */
    private static final Duration LEFT = Duration.ofHours(2);
    private static final String PREFIX = "jtests-film-";
    private static final AtomicBoolean SWEPT = new AtomicBoolean();

    private final Path folder;
    private final List<Shot> shots = new ArrayList<>();
    private boolean cut;
    private long ended = -1;

    public Film() throws IOException {
        folder = Files.createTempDirectory(PREFIX);
        if (SWEPT.compareAndSet(false, true)) sweepLeftovers(folder.getParent());
    }

    /** The frames' folders a JTests left in {@code temporary}, killed while it filmed, deleted: their pictures may show a username. */
    static void sweepLeftovers(Path temporary) {
        try (Stream<Path> folders = Files.list(temporary)) {
            long before = System.currentTimeMillis() - LEFT.toMillis();
            for (Path left : folders.filter(each -> each.getFileName().toString().startsWith(PREFIX) && Files.isDirectory(each)).toList()) {
                if (Files.getLastModifiedTime(left).toMillis() < before) delete(left);
            }
        } catch (IOException ignored) {
            // the temporary folder unread: nothing is swept this time
        }
    }

    /**
     * Keeps a frame: none after the film's end, past its longest, or painted before the last one kept; one painted
     * less than {@link #SHORTEST_MS} after the last kept takes that one's place.
     */
    public synchronized void add(Browser.Frame frame) {
        if (ended >= 0) return;
        boolean instead = false;
        if (!shots.isEmpty()) {
            if (frame.millis() <= shots.getLast().millis()) return;
            if (frame.millis() - shots.getFirst().millis() > LONGEST.toMillis()) {
                cut = true;
                return;
            }
            instead = shots.size() > 1 && frame.millis() - shots.getLast().millis() < SHORTEST_MS;
        }
        Path file = instead ? shots.getLast().jpeg() : folder.resolve(String.format("%06d.jpg", shots.size()));
        try {
            Dimension size = size(frame.jpeg());
            Files.write(file, frame.jpeg());
            Shot shot = new Shot(file, instead ? shots.getLast().millis() : frame.millis(), size.width, size.height);
            if (instead) shots.set(shots.size() - 1, shot);
            else shots.add(shot);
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
        delete(folder);
    }

    private static void delete(Path folder) {
        try (Stream<Path> files = Files.walk(folder)) {
            for (Path each : files.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(each);
        } catch (IOException failed) {
            LOG.log(Level.WARNING, "a film's frames could not all be deleted from " + folder, failed);
        }
    }

    /** A JPEG's size, read from its header alone. */
    private static Dimension size(byte[] jpeg) throws IOException {
        try (ImageInputStream in = ImageIO.createImageInputStream(new ByteArrayInputStream(jpeg))) {
            Iterator<ImageReader> readers = in == null ? null : ImageIO.getImageReaders(in);
            if (readers == null || !readers.hasNext()) throw new IOException("a frame that is no picture");
            ImageReader reader = readers.next();
            try {
                reader.setInput(in, true, true);
                return new Dimension(reader.getWidth(0), reader.getHeight(0));
            } finally {
                reader.dispose();
            }
        }
    }

    /**
     * A frame's picture at the film's size: as it is when it has that size, else scaled to fit, centred on black — a
     * window resized while filmed paints frames of another size, which a movie cannot hold.
     */
    public static BufferedImage fitted(Shot shot, int width, int height) throws IOException {
        BufferedImage picture = ImageIO.read(shot.jpeg().toFile());
        if (picture == null) throw new IOException("A frame of the film is no picture: " + shot.jpeg());
        if (picture.getWidth() == width && picture.getHeight() == height) return picture;
        BufferedImage fitted = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        double scale = Math.min((double) width / picture.getWidth(), (double) height / picture.getHeight());
        int w = (int) Math.round(picture.getWidth() * scale), h = (int) Math.round(picture.getHeight() * scale);
        Graphics2D drawn = fitted.createGraphics();
        try {
            drawn.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            drawn.drawImage(picture, (width - w) / 2, (height - h) / 2, w, h, null);
        } finally {
            drawn.dispose();
        }
        return fitted;
    }
}
