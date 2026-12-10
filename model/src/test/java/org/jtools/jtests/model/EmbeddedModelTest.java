package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.integrated.IntegratedModels;
import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The integrated model as JTests runs it from its data folder, where a model pack is imported: llama.cpp's server
 * there, the GGUF model chosen in its models/. Its command line names them; one model at a time. Then the real one,
 * llama.cpp's Linux build and Qwen3-1.7B from the project's external/dist/ (scripts/linux/setup.sh --model), the
 * whole llama.cpp archive unpacked into a data folder — skipped where they are not: it answers a step the parser
 * accepts, with no thinking left in it, and its server stops with the model.
 */
class EmbeddedModelTest {

    /** The project's external/dist/: the tests run from the root of the repository. */
    private static final Path DIST = Path.of("external/dist");

    @Test
    void runsTheDataFoldersServerWithTheModelChosen(@TempDir Path temp) throws Exception {
        Path data = Files.createDirectories(temp.resolve("llm/models"));
        Path server = Files.writeString(temp.resolve("llm").resolve(System.getProperty("os.name").toLowerCase().contains("windows")
                ? "llama-server.exe" : "llama-server"), "#!/bin/sh\n");
        assertTrue(server.toFile().setExecutable(true));
        Files.writeString(data.resolve("A-Q4.gguf"), "GGUF a");
        Files.writeString(data.resolve("B-Q8.gguf"), "GGUF b");
        IntegratedModels integrated = new IntegratedModels(temp.resolve("llm"), List.of());
        try (ModelCatalogue catalogue = new ModelCatalogue()) {
            LanguageModel a = catalogue.integrated(integrated.server().orElseThrow(), integrated.resolve("A-Q4.gguf"));
            EmbeddedModel embedded = assertInstanceOf(EmbeddedModel.class, a);
            assertEquals(List.of(server.toString(), "-m", data.resolve("A-Q4.gguf").toString(), "--host", "127.0.0.1", "--port", "4321",
                    "-c", "16384", "--reasoning", "off", "--no-webui"), embedded.command(4321));
            assertEquals("the integrated model (A-Q4.gguf, llama.cpp)", a.describe());
            assertSame(a, catalogue.integrated(server, integrated.resolve("A-Q4.gguf")), "one server for the model, started once");
            assertNotSame(a, catalogue.integrated(server, integrated.resolve("B-Q8.gguf")), "another model, another server");
        }
    }

    @Test
    void answersAStepFromThePageAndStops(@TempDir Path temp) throws Exception {
        Path dist = DIST;
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"), "llama.cpp's Linux build");
        assumeTrue(Files.exists(dist.resolve("model.gguf")) && Files.exists(dist.resolve("llm-linux.tar.gz")),
                "the model and llama.cpp: scripts/linux/setup.sh --model");
        Path llm = Files.createDirectories(temp.resolve("llm/models"));
        int unpacked = new ProcessBuilder("tar", "-xzf", dist.resolve("llm-linux.tar.gz").toString(), "-C", temp.resolve("llm").toString(),
                "--strip-components", "1").inheritIO().start().waitFor();
        assumeTrue(unpacked == 0, "llama.cpp unpacked");
        Files.createSymbolicLink(llm.resolve("Qwen3-1.7B-Q8_0.gguf"), dist.resolve("model.gguf").toAbsolutePath());
        IntegratedModels integrated = new IntegratedModels(temp.resolve("llm"), List.of());
        try (ModelCatalogue catalogue = new ModelCatalogue()) {
            LanguageModel model = catalogue.integrated(integrated.server().orElseThrow(), integrated.resolve(""));
            PageSnapshot page = new PageSnapshot("http://127.0.0.1:8080/home", "Home",
                    "- heading \"Welcome\" [level=1]\n- navigation:\n  - link \"Orders\"\n  - link \"Help\"");
            String answer = model.answer(StepPrompt.next("Open the orders", false, List.of(), "", "", page, "", model.maxPageChars()));
            assertFalse(answer.contains("<think>"), answer);
            NextStep next = StepParser.parse(answer, URI.create("http://127.0.0.1:8080"));
            assertInstanceOf(NextStep.Proposed.class, next, answer);
            assertTrue(answer.toLowerCase().contains("orders"), answer);
            assertThrows(ModelException.class, () -> model.answer(new ModelRequest("s", "q", new byte[] {1})), "no images");
        }
        assertFalse(ProcessHandle.allProcesses().anyMatch(process -> process.info().command().orElse("").endsWith("llama-server")
                && process.info().arguments().map(args -> String.join(" ", args).contains(temp.toString())).orElse(false)),
                "the server stopped with the model");
    }
}
