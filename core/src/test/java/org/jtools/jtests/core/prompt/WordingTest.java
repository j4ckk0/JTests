package org.jtools.jtests.core.prompt;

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

import org.junit.jupiter.api.Test;

class WordingTest {

    @Test
    void putsAShortFrenchRequestInEnglishOnly() {
        assertTrue(Wording.isToTranslate("Va dans les réglages"));
        assertTrue(Wording.isToTranslate("Garde l'historique pendant 90 jours"));
        assertTrue(Wording.isToTranslate("Mets lea comme nom d'utilisateur"));
        assertFalse(Wording.isToTranslate("Open D'Angelo's orders"), "a name");
        assertFalse(Wording.isToTranslate("Go to the settings"));
        assertFalse(Wording.isToTranslate("1. Ouvre les commandes\n2. Ouvre la première"), "a list is told as it is");
        assertFalse(Wording.isToTranslate("Ouvre les commandes, ".repeat(20)));
    }

    @Test
    void tellsTheEnglishAndLooksForTheWordsOfBoth() {
        assertEquals(new Wording("Va dans les réglages", "Go to the settings Va dans les réglages"),
                Wording.translated("Va dans les réglages", "Go to the settings").orElseThrow().inTheirWords("Va dans les réglages"));
        assertEquals(new Wording("Go to the settings", "Go to the settings Va dans les réglages"),
                Wording.translated("Va dans les réglages", " Go to the settings\n").orElseThrow());
    }

    @Test
    void refusesAnEnglishThatLostWhatThePersonWroteExactly() {
        assertTrue(Wording.translated("Appelle la page « Boutique »", "Call the page \"Boutique\"").isPresent());
        assertTrue(Wording.translated("Appelle la page « Boutique »", "Call the page \"Store\"").isEmpty(), "a text between quotes");
        assertTrue(Wording.translated("Ouvre la source Demo readings", "Open the source demo settings").isEmpty(), "a name");
        assertTrue(Wording.translated("Mets-le à 08:30", "Set it to 8:30 AM").isEmpty(), "a figure");
        assertTrue(Wording.translated("Écris à lea@example.com, puis envoie", "Write to lea@example.com, then send").isPresent());
        assertTrue(Wording.translated("N'utilise que l'IPv6", "Use only IPv6").isPresent(), "\"l'\" is no part of the name");
        assertTrue(Wording.translated("Ouvre les commandes", "").isEmpty());
        assertTrue(Wording.translated("Ouvre les commandes", "Sure!\nOpen the orders").isEmpty(), "no translation alone");
    }
}
