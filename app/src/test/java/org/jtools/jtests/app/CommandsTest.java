package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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

import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.movie.MovieFormat;
import org.junit.jupiter.api.Test;

class CommandsTest {

    @Test
    void namesACommandOnlyByItsFirstArgument() {
        assertEquals(Optional.of("run"), Commands.named(new String[] {"run", "Shop", "CartTest"}));
        assertEquals(Optional.of("movie"), Commands.named(new String[] {"Movie", "Shop", "CartTest"}));
        assertTrue(Commands.named(new String[] {"--port", "9000"}).isEmpty(), "the program and its page");
        assertTrue(Commands.named(new String[] {}).isEmpty());
        assertTrue(Commands.named(new String[] {"data.csv", "run"}).isEmpty());
    }

    @Test
    void readsARunOfSeveralTestsWithItsOptionsAnywhere() {
        Commands.Asked asked = Commands.read(new String[] {"run", "--watch", "Shop", "CartTest", "--workspace", "/tmp/w", "PayTest", "--browser", "msedge"});
        assertEquals("run", asked.command());
        assertEquals("Shop", asked.site());
        assertEquals(List.of("CartTest", "PayTest"), asked.names());
        assertTrue(asked.watch());
        assertEquals(Path.of("/tmp/w"), asked.workspace());
        assertEquals("msedge", asked.browser());
    }

    @Test
    void readsAMovieAndADemo() {
        Commands.Asked movie = Commands.read(new String[] {"movie", "Shop", "CartTest", "--format", "WebM", "--out", "cart.webm", "--pause", "0.5", "--headless"});
        assertEquals(MovieFormat.WEBM, movie.format());
        assertEquals(Path.of("cart.webm"), movie.out());
        assertEquals(Duration.ofMillis(500), movie.pause());
        assertTrue(movie.headless());
        Commands.Asked demo = Commands.read(new String[] {"demo", "Shop", "CartTest"});
        assertEquals(MovieFormat.GIF, demo.format(), "unused");
        assertFalse(demo.headless());
    }

    @Test
    void refusesACommandLineThatDoesNotSayEnoughOrSaysWhatTheCommandDoesNotTake() {
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"run", "Shop"}), "no test");
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"demo", "Shop", "A", "B"}), "one test");
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"demo", "Shop", "A", "--headless"}), "a demo is shown");
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"demo", "Shop", "A", "--watch"}));
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"run", "Shop", "A", "--out", "x.gif"}));
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"movie", "Shop", "A", "--format", "avi"}));
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"movie", "Shop", "A", "--pause"}), "a value missing");
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"movie", "Shop", "A", "--pause", "600"}));
        assertThrows(IllegalArgumentException.class, () -> Commands.read(new String[] {"run", "Shop", "A", "--fast"}), "unknown option");
        assertThrows(Commands.Help.class, () -> Commands.read(new String[] {"run", "--help"}));
    }
}
