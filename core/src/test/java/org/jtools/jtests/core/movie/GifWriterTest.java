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

import static org.jtools.jtests.core.movie.FilmTest.frame;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.metadata.IIOMetadataNode;
import javax.imageio.stream.ImageInputStream;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class GifWriterTest {

    @Test
    void showsEachFrameUntilTheNextAndLoops(@TempDir Path folder) throws Exception {
        Path gif = folder.resolve("demo.gif");
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            film.add(frame(0x00ff00, 1_500));
            film.add(frame(0x0000ff, 1_505));
            film.add(frame(0xffffff, 3_000));
            film.end(3_000);
            GifWriter.write(film, gif);
        }
        List<Integer> delays = new ArrayList<>();
        boolean loops = false;
        ImageReader reader = ImageIO.getImageReadersByFormatName("gif").next();
        try (ImageInputStream in = ImageIO.createImageInputStream(gif.toFile())) {
            reader.setInput(in);
            int count = reader.getNumImages(true);
            for (int i = 0; i < count; i++) {
                IIOMetadataNode root = (IIOMetadataNode) reader.getImageMetadata(i).getAsTree("javax_imageio_gif_image_1.0");
                delays.add(Integer.parseInt(((IIOMetadataNode) root.getElementsByTagName("GraphicControlExtension").item(0)).getAttribute("delayTime")));
                if (i == 0) loops = root.getElementsByTagName("ApplicationExtension").getLength() == 1;
            }
            int second = reader.read(1).getRGB(10, 10);
            assertTrue((second & 0xff) > 200 && (second >> 8 & 0xff) < 60 && (second >> 16 & 0xff) < 60, "the blue frame second: " + Integer.toHexString(second));
        } finally {
            reader.dispose();
        }
        assertEquals(List.of(50, 150, 200), delays, "half a second; the green frame, shown 5 ms, left to the blue; the last held 2 s");
        assertTrue(loops);
    }
}
