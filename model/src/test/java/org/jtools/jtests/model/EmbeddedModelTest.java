package org.jtools.jtests.model;

/*-
 * #%L
 * JTests model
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
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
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
        try (ModelProviders providers = new ModelProviders()) {
            LanguageModel a = providers.integrated(integrated.server().orElseThrow(), integrated.resolve("A-Q4.gguf"));
            EmbeddedModel embedded = assertInstanceOf(EmbeddedModel.class, a);
            assertEquals(List.of(server.toString(), "-m", data.resolve("A-Q4.gguf").toString(), "--host", "127.0.0.1", "--port", "4321",
                    "-c", "16384", "--cache-ram", "1024", "--sleep-idle-seconds", "600", "--reasoning", "off", "--no-webui"), embedded.command(4321));
            assertEquals("the integrated model (A-Q4.gguf, llama.cpp)", a.describe());
            assertEquals(EmbeddedModel.MAX_PAGE_CHARS, a.maxTreeAndElementsChars(), "a page's tree and elements in one page's room");
            assertSame(a, providers.integrated(server, integrated.resolve("A-Q4.gguf")), "one server for the model, started once");
            assertNotSame(a, providers.integrated(server, integrated.resolve("B-Q8.gguf")), "another model, another server");
        }
    }

    /** A question with no picture: what a fake server is never asked, for it never answers. */
    private static final ModelRequest QUESTION = new ModelRequest("system", "question", null);

    private static boolean onLinux() { return System.getProperty("os.name").toLowerCase().contains("linux"); }

    /** A model whose server is that shell script, in a folder of its own. */
    private static EmbeddedModel scripted(Path temp, String name, String script) throws IOException {
        Path folder = Files.createDirectories(temp.resolve(name));
        Path server = Files.writeString(folder.resolve("llama-server"), "#!/bin/sh\n" + script);
        assertTrue(server.toFile().setExecutable(true));
        return new EmbeddedModel(server, folder.resolve("Model.gguf"), "Model.gguf");
    }

    @Test
    void saysWhyItsServerStoppedAsItStarted(@TempDir Path temp) throws Exception {
        assumeTrue(onLinux(), "a shell script as the server");
        EmbeddedModel missing = scripted(temp, "missing", "echo './llama-server: error while loading shared libraries: libssl.so.3: "
                + "cannot open shared object file: No such file or directory' >&2\nexit 127\n");
        String why = assertThrows(ModelException.class, () -> missing.answer(QUESTION)).getMessage();
        assertTrue(why.contains("libssl.so.3: cannot open shared object file") && why.contains("OpenSSL 3") && !why.contains("memory"), why);

        EmbeddedModel tooBig = scripted(temp, "big", "echo 'llama_model_load: error loading model: failed to allocate buffer'\nexit 1\n");
        why = assertThrows(ModelException.class, () -> tooBig.answer(QUESTION)).getMessage();
        assertTrue(why.contains("exit 1") && why.contains("failed to allocate buffer") && why.contains("Is there memory enough for Model.gguf"), why);

        EmbeddedModel other = scripted(temp, "other", "echo 'main: unknown argument: --no-webui'\nexit 1\n");
        why = assertThrows(ModelException.class, () -> other.answer(QUESTION)).getMessage();
        assertTrue(why.endsWith("its server saying: main: unknown argument: --no-webui."), why);

        EmbeddedModel silent = scripted(temp, "silent", "exit 3\n");
        why = assertThrows(ModelException.class, () -> silent.answer(QUESTION)).getMessage();
        assertTrue(why.contains("exit 3") && why.contains("is there memory enough"), why);
    }

    @Test
    void neverStartsItsServerAgainOnceClosed(@TempDir Path temp) throws Exception {
        assumeTrue(onLinux(), "a shell script as the server");
        Path starts = temp.resolve("starts");
        EmbeddedModel model = scripted(temp, "counted", "echo started >> '" + starts + "'\nexit 1\n");
        assertThrows(ModelException.class, () -> model.answer(QUESTION));
        assertThrows(ModelException.class, () -> model.answer(QUESTION));
        assertEquals(2, Files.readAllLines(starts).size(), "a start that failed is tried again at the next question");

        model.close();
        assertEquals(EmbeddedModel.CLOSED, assertThrows(ModelException.class, () -> model.answer(QUESTION)).getMessage());
        assertEquals(2, Files.readAllLines(starts).size(), "a question still holding a closed model starts no server");

        // as the providers close the model it replaces, or stops before a model's files change
        try (ModelProviders providers = new ModelProviders()) {
            IntegratedModels integrated = new IntegratedModels(Files.createDirectories(temp.resolve("data/models")).getParent(), List.of());
            Files.copy(temp.resolve("counted/llama-server"), temp.resolve("data/llama-server"));
            assertTrue(temp.resolve("data/llama-server").toFile().setExecutable(true));
            Files.writeString(temp.resolve("data/models/A.gguf"), "GGUF a");
            LanguageModel held = providers.integrated(integrated.server().orElseThrow(), integrated.resolve("A.gguf"));
            providers.stopIntegrated();
            assertEquals(EmbeddedModel.CLOSED, assertThrows(ModelException.class, () -> held.answer(QUESTION)).getMessage());
        }
        assertEquals(2, Files.readAllLines(starts).size());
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
        try (ModelProviders providers = new ModelProviders()) {
            LanguageModel model = providers.integrated(integrated.server().orElseThrow(), integrated.resolve(""));
            PageSnapshot page = new PageSnapshot("http://127.0.0.1:8080/home", "Home",
                    "- heading \"Welcome\" [level=1]\n- navigation:\n  - link \"Orders\"\n  - link \"Help\"");
            String answer = model.answer(StepPrompt.next("Open the orders", false, "", List.of(), "", "", page, "", model.maxTreeAndElementsChars()));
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
