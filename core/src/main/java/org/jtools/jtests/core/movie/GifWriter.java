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

import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.io.OutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOInvalidTreeException;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * A film as an animated GIF, written with the Java runtime's ImageIO alone: each frame shown until the next was
 * painted, the last until the film's end, the whole played again and again. Each frame holds only what changed since
 * the one before — a pointer moving is a few hundred pixels, not the page. A GIF has 256 colours a frame: a page's
 * gradients show bands.
 */
public final class GifWriter {
    /** A GIF's delays are counted in hundredths of a second, two at least: browsers show a shorter one slower. */
    private static final long SHORTEST_CS = 2;
    private static final int LONGEST_CS = 0xFFFF;

    private GifWriter() {
    }

    /** Writes the film's frames to {@code out}; refused for a film with none, or not ended. */
    public static void write(Film film, Path out) throws IOException {
        List<Film.Shot> shots = film.shots();
        long ended = film.ended();
        if (shots.isEmpty() || ended < 0) throw new IOException("The film has no frame, or has not ended.");
        long start = shots.getFirst().millis();
        int width = shots.getFirst().width(), height = shots.getFirst().height();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (OutputStream file = Files.newOutputStream(out); ImageOutputStream stream = ImageIO.createImageOutputStream(file)) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            // what the GIF shows so far: each frame draws over it only what changed
            int[] shown = null;
            // in hundredths from the film's start, each frame's own: rounding does not add up over a long film
            long shownUntil = 0;
            for (int i = 0; i < shots.size(); i++) {
                long next = Math.round(((i + 1 < shots.size() ? shots.get(i + 1).millis() : ended) - start) / 10.0);
                long delay = next - shownUntil;
                // too short to be shown: the next frame takes its time
                if (delay < SHORTEST_CS && i + 1 < shots.size()) continue;
                BufferedImage image = Film.fitted(shots.get(i), width, height);
                int[] pixels = image.getRGB(0, 0, width, height, null, 0, width);
                Rectangle changed = shown == null ? new Rectangle(width, height) : changed(shown, pixels, width, height);
                BufferedImage part = copy(image, changed);
                for (long left = Math.max(delay, SHORTEST_CS); left > 0; left -= LONGEST_CS) {
                    writer.writeToSequence(new IIOImage(part, null, metadata(writer, part, (int) Math.min(left, LONGEST_CS), changed, shown == null)), null);
                }
                shown = pixels;
                shownUntil = next;
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    /** The smallest rectangle holding every pixel that differs; one pixel, the same, when none does. */
    static Rectangle changed(int[] before, int[] after, int width, int height) {
        int top = -1, bottom = -1, left = width, right = -1;
        for (int y = 0; y < height; y++) {
            int row = y * width;
            int first = -1, last = -1;
            for (int x = 0; x < width; x++) {
                if (before[row + x] != after[row + x]) {
                    if (first < 0) first = x;
                    last = x;
                }
            }
            if (first < 0) continue;
            if (top < 0) top = y;
            bottom = y;
            left = Math.min(left, first);
            right = Math.max(right, last);
        }
        return top < 0 ? new Rectangle(0, 0, 1, 1) : new Rectangle(left, top, right - left + 1, bottom - top + 1);
    }

    /** That part of a picture, as a picture of its own. */
    private static BufferedImage copy(BufferedImage image, Rectangle part) {
        BufferedImage copy = new BufferedImage(part.width, part.height, BufferedImage.TYPE_INT_RGB);
        copy.setRGB(0, 0, part.width, part.height, image.getRGB(part.x, part.y, part.width, part.height, null, 0, part.width), 0, part.width);
        return copy;
    }


    /**
     * A frame's metadata: drawn at {@code where} over what is shown, left there, and shown {@code delay} hundredths of
     * a second; the first also says the GIF loops forever.
     */
    private static IIOMetadata metadata(ImageWriter writer, BufferedImage image, int delay, Rectangle where, boolean first) throws IOException {
        ImageWriteParam param = writer.getDefaultWriteParam();
        IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
        String format = metadata.getNativeMetadataFormatName();
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
        IIOMetadataNode descriptor = (IIOMetadataNode) root.getElementsByTagName("ImageDescriptor").item(0);
        descriptor.setAttribute("imageLeftPosition", Integer.toString(where.x));
        descriptor.setAttribute("imageTopPosition", Integer.toString(where.y));
        IIOMetadataNode control = new IIOMetadataNode("GraphicControlExtension");
        control.setAttribute("disposalMethod", "none");
        control.setAttribute("userInputFlag", "FALSE");
        control.setAttribute("transparentColorFlag", "FALSE");
        control.setAttribute("delayTime", Integer.toString(delay));
        control.setAttribute("transparentColorIndex", "0");
        root.appendChild(control);
        if (first) {
            IIOMetadataNode extensions = new IIOMetadataNode("ApplicationExtensions");
            IIOMetadataNode loop = new IIOMetadataNode("ApplicationExtension");
            loop.setAttribute("applicationID", "NETSCAPE");
            loop.setAttribute("authenticationCode", "2.0");
            // sub-block 1, then the number of times to play it again, 0 for ever, low byte first
            loop.setUserObject(new byte[] {1, 0, 0});
            extensions.appendChild(loop);
            root.appendChild(extensions);
        }
        try {
            metadata.setFromTree(format, root);
        } catch (IIOInvalidTreeException invalid) {
            throw new IOException("The GIF frame's metadata was refused: " + invalid.getMessage(), invalid);
        }
        return metadata;
    }
}
