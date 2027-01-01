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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import javax.imageio.ImageIO;

import org.jtools.jtests.core.port.Browser;
import org.junit.jupiter.api.Test;

class FilmTest {

    /** A frame of one colour, as a browser hands it. */
    static Browser.Frame frame(int rgb, long millis) throws Exception {
        BufferedImage image = new BufferedImage(64, 48, BufferedImage.TYPE_INT_RGB);
        for (int x = 0; x < 64; x++) for (int y = 0; y < 48; y++) image.setRGB(x, y, rgb);
        ByteArrayOutputStream jpeg = new ByteArrayOutputStream();
        ImageIO.write(image, "jpg", jpeg);
        return new Browser.Frame(jpeg.toByteArray(), millis);
    }

    @Test
    void keepsTheFramesInOrderOnDiskAndDeletesThemOnClose() throws Exception {
        Path folder;
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            film.add(frame(0x00ff00, 900));
            film.add(frame(0x0000ff, 1_500));
            List<Film.Shot> shots = film.shots();
            assertEquals(List.of(1_000L, 1_500L), shots.stream().map(Film.Shot::millis).toList(), "a frame painted before the last is dropped");
            assertTrue(Files.isRegularFile(shots.getFirst().jpeg()));
            folder = shots.getFirst().jpeg().getParent();
            film.end(1_600);
            assertEquals(3_500, film.ended(), "the last frame held two seconds at least");
            film.add(frame(0xffffff, 1_700));
            assertEquals(2, film.shots().size(), "nothing after the end");
        }
        assertFalse(Files.exists(folder));
    }

    @Test
    void dropsTheFramesPastTheLongestFilm() throws Exception {
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 0));
            film.add(frame(0x00ff00, Film.LONGEST.toMillis() + 1));
            assertEquals(1, film.shots().size());
            assertTrue(film.cut());
            film.end(Film.LONGEST.toMillis() * 2);
            assertEquals(Film.LONGEST.toMillis(), film.ended(), "ended at its longest");
        }
    }

    @Test
    void keepsTenFramesASecondAtMostEachTheNewestOfItsTime() throws Exception {
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            film.add(frame(0x00ff00, 1_200));
            film.add(frame(0x0000ff, 1_230));
            film.add(frame(0xffffff, 1_260));
            film.add(frame(0x000000, 1_310));
            List<Film.Shot> shots = film.shots();
            assertEquals(List.of(1_000L, 1_200L, 1_310L), shots.stream().map(Film.Shot::millis).toList());
            int rgb = ImageIO.read(shots.get(1).jpeg().toFile()).getRGB(5, 5);
            assertTrue((rgb >> 16 & 0xff) > 200 && (rgb >> 8 & 0xff) > 200 && (rgb & 0xff) > 200, "the newest of its 100 ms: white");
        }
    }

    @Test
    void fitsAFrameOfAnotherSizeToTheFilms() throws Exception {
        try (Film film = new Film()) {
            film.add(frame(0xff0000, 1_000));
            Film.Shot shot = film.shots().getFirst();
            assertEquals(List.of(64, 48), List.of(shot.width(), shot.height()));
            java.awt.image.BufferedImage fitted = Film.fitted(shot, 128, 128);
            assertEquals(List.of(128, 128), List.of(fitted.getWidth(), fitted.getHeight()));
            assertEquals(0, fitted.getRGB(64, 5) & 0xffffff, "scaled to fit, centred on black");
            assertTrue((fitted.getRGB(64, 64) >> 16 & 0xff) > 200, "the picture in the middle");
        }
    }
}
