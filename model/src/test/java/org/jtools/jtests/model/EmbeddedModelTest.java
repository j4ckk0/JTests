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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.port.Browser.PageSnapshot;
import org.jtools.jtests.core.port.LanguageModel.ModelException;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.prompt.StepPrompt;
import org.jtools.jtests.core.step.NextStep;
import org.jtools.jtests.core.step.StepParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The integrated model as a "with model" distribution runs it: llama.cpp's server and Qwen3-1.7B, from external/dist/
 * (scripts/linux/setup.sh --model), on Linux; skipped where they are not. It answers a step the parser accepts, with
 * no thinking left in it, and its server stops once the model is closed.
 */
class EmbeddedModelTest {

    private static final Path DIST = Path.of("external/dist");

    @Test
    void answersAStepFromThePageAndStops(@TempDir Path llm) throws Exception {
        assumeTrue(System.getProperty("os.name").toLowerCase().contains("linux"), "llama.cpp's Linux build");
        assumeTrue(Files.exists(DIST.resolve("model.gguf")) && Files.exists(DIST.resolve("llm-linux.tar.gz")),
                "the model and llama.cpp: scripts/linux/setup.sh --model");
        int unpacked = new ProcessBuilder("tar", "-xzf", DIST.resolve("llm-linux.tar.gz").toString(), "-C", llm.toString(),
                "--strip-components", "1").inheritIO().start().waitFor();
        assumeTrue(unpacked == 0, "llama.cpp unpacked");
        Files.createSymbolicLink(llm.resolve("model.gguf"), DIST.resolve("model.gguf").toAbsolutePath());
        System.setProperty(EmbeddedModel.FOLDER_PROPERTY, llm.toString());
        try (EmbeddedModel model = EmbeddedModel.find().orElseThrow()) {
            PageSnapshot page = new PageSnapshot("http://127.0.0.1:8080/home", "Home",
                    "- heading \"Welcome\" [level=1]\n- navigation:\n  - link \"Orders\"\n  - link \"Help\"");
            String answer = model.answer(StepPrompt.next("Open the orders", false, List.of(), "", "", page, "", model.maxPageChars()));
            assertFalse(answer.contains("<think>"), answer);
            NextStep next = StepParser.parse(answer, URI.create("http://127.0.0.1:8080"));
            assertInstanceOf(NextStep.Proposed.class, next, answer);
            assertTrue(answer.toLowerCase().contains("orders"), answer);
            assertThrows(ModelException.class, () -> model.answer(new ModelRequest("s", "q", new byte[] {1})), "no images");
        } finally {
            System.clearProperty(EmbeddedModel.FOLDER_PROPERTY);
        }
        assertFalse(ProcessHandle.allProcesses().anyMatch(process -> process.info().command().orElse("").endsWith("llama-server")
                && process.info().arguments().map(args -> String.join(" ", args).contains(llm.toString())).orElse(false)),
                "the server stopped with the model");
    }
}
