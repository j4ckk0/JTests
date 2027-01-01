package org.jtools.jtests.core;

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
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.integrated.IntegratedModels;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModels;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * An integrated model chosen by its name: offered once llama.cpp and a model are in the data folder, run as the
 * program's models run it — that server, that file —, stopped when another provider is chosen, and no longer chosen
 * once removed.
 */
class IntegratedChoiceTest {

    private static final byte[] GGUF = "GGUF a model".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final LanguageModel ANSWER = new LanguageModel() {
        @Override
        public String answer(ModelRequest request) { return "{}"; }

        @Override
        public String describe() { return "fake"; }
    };

    @TempDir
    Path temp;
    private Path data;
    /** What the program's models were asked: each integrated model's server and file. */
    private final List<String> asked = new ArrayList<>();
    private final AtomicInteger stops = new AtomicInteger();
    private final LanguageModels models = new LanguageModels() {
        @Override
        public LanguageModel of(ModelSettings settings) { return ANSWER; }

        @Override
        public LanguageModel integrated(Path server, IntegratedModel model) {
            asked.add(data.relativize(server) + " " + data.relativize(model.file()));
            return ANSWER;
        }

        @Override
        public void stopIntegrated() { stops.incrementAndGet(); }
    };
    private ModelSettingsStore store;

    @BeforeEach
    void dataFolder() throws Exception {
        data = temp.resolve("llm");
        store = ModelSettingsStore.inMemory();
    }

    private ModelChoice choice() { return new ModelChoice(models, store, text -> false, new IntegratedModels(data, List.of())); }

    /** What a pack's import leaves in the data folder: llama.cpp's server, and models. */
    private void imported(String... names) throws Exception {
        Files.createDirectories(data.resolve("models"));
        Path server = data.resolve(System.getProperty("os.name").toLowerCase().contains("windows") ? "llama-server.exe" : "llama-server");
        Files.writeString(server, "#!/bin/sh\n");
        server.toFile().setExecutable(true);
        for (String name : names) Files.write(data.resolve("models").resolve(name), GGUF);
    }

    @Test
    void aJTestsWithoutAModelOffersNone() {
        ModelChoice choice = choice();
        assertFalse(choice.offers(ModelSettings.Provider.EMBEDDED));
        assertEquals(ModelSettings.Provider.NONE, choice.modelSettings().provider());
        JTestsException refused = assertThrows(JTestsException.class, () -> choice.useModel(ModelSettings.embedded()));
        assertTrue(refused.getMessage().contains("import llama.cpp, then a GGUF model"), refused.getMessage());

        // a choice kept by a with-model JTests 1.2.0, in a JTests that has none: kept, not ready, and Build says why
        store.save(ModelSettings.embedded());
        ModelChoice kept = choice();
        assertEquals(ModelSettings.Provider.EMBEDDED, kept.modelSettings().provider());
        assertFalse(kept.ready());
        assertTrue(assertThrows(JTestsException.class, kept::model).getMessage().contains("import llama.cpp, then a GGUF model"));
    }

    @Test
    void runsTheIntegratedModelChosenByName() throws Exception {
        imported("A.gguf", "B.gguf");
        ModelChoice choice = choice();
        assertTrue(choice.offers(ModelSettings.Provider.EMBEDDED));
        assertEquals(ModelSettings.Provider.EMBEDDED, choice.modelSettings().provider(), "nothing chosen yet: the integrated model answers");
        assertEquals("A.gguf", choice.chosenIntegrated());

        choice.useModel(new ModelSettings(ModelSettings.Provider.EMBEDDED, "", "B.gguf", ""));
        assertSame(ANSWER, choice.model());
        assertEquals(List.of(serverName() + " " + Path.of("models", "B.gguf")), asked);
        assertEquals("B.gguf", store.load().model(), "the choice kept by name");
        assertThrows(JTestsException.class, () -> choice.useModel(new ModelSettings(ModelSettings.Provider.EMBEDDED, "", "C.gguf", "")));

        int before = stops.get();
        choice.useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "qwen3:1.7b", ""));
        assertEquals(before + 1, stops.get(), "the integrated model left lets go of its memory");
    }

    @Test
    void aRemovedModelIsNoLongerTheOneChosen() throws Exception {
        imported("A.gguf", "B.gguf");
        ModelChoice choice = choice();
        choice.useModel(new ModelSettings(ModelSettings.Provider.EMBEDDED, "", "B.gguf", ""));
        choice.removeIntegrated("B.gguf");
        assertEquals(ModelSettings.Provider.EMBEDDED, choice.modelSettings().provider());
        assertEquals("A.gguf", choice.chosenIntegrated(), "the first one left");
        choice.removeIntegrated("A.gguf");
        assertEquals(ModelSettings.Provider.NONE, choice.modelSettings().provider());
        assertEquals(ModelSettings.Provider.NONE, store.load().provider());
        assertTrue(stops.get() >= 2, "the server stopped before each removal");
    }

    private static String serverName() {
        return System.getProperty("os.name").toLowerCase().contains("windows") ? "llama-server.exe" : "llama-server";
    }
}
