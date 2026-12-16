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

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageTypeSpecifier;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.metadata.IIOMetadata;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageOutputStream;

/**
 * A film as an animated GIF, written with the Java runtime's ImageIO alone: each frame shown until the next was
 * painted, the last until the film's end, the whole played again and again. A GIF has 256 colours a frame: a page's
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
        ImageWriter writer = ImageIO.getImageWritersByFormatName("gif").next();
        try (ImageOutputStream stream = ImageIO.createImageOutputStream(Files.newOutputStream(out))) {
            writer.setOutput(stream);
            writer.prepareWriteSequence(null);
            boolean first = true;
            // in hundredths from the film's start, each frame's own: rounding does not add up over a long film
            long shownUntil = 0;
            for (int i = 0; i < shots.size(); i++) {
                long next = Math.round(((i + 1 < shots.size() ? shots.get(i + 1).millis() : ended) - start) / 10.0);
                long delay = next - shownUntil;
                // too short to be shown: the next frame takes its time
                if (delay < SHORTEST_CS && i + 1 < shots.size()) continue;
                BufferedImage image = ImageIO.read(shots.get(i).jpeg().toFile());
                if (image == null) throw new IOException("A frame of the film is no picture: " + shots.get(i).jpeg());
                for (long left = Math.max(delay, SHORTEST_CS); left > 0; left -= LONGEST_CS) {
                    writer.writeToSequence(new IIOImage(image, null, metadata(writer, image, (int) Math.min(left, LONGEST_CS), first)), null);
                    first = false;
                }
                shownUntil = next;
            }
            writer.endWriteSequence();
        } finally {
            writer.dispose();
        }
    }

    /** A frame's metadata: shown {@code delay} hundredths of a second; the first also says the GIF loops forever. */
    private static IIOMetadata metadata(ImageWriter writer, BufferedImage image, int delay, boolean first) throws IOException {
        ImageWriteParam param = writer.getDefaultWriteParam();
        IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), param);
        String format = metadata.getNativeMetadataFormatName();
        IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree(format);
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
        } catch (javax.imageio.metadata.IIOInvalidTreeException invalid) {
            throw new IOException("The GIF frame's metadata was refused: " + invalid.getMessage(), invalid);
        }
        return metadata;
    }
}
