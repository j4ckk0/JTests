package org.jtools.jtests.core.integrated;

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
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** llama.cpp installed from its release's own archive, as GitHub serves it: what the user downloads instead of a model pack. */
class LlamaCppImportTest {

    @TempDir
    Path temp;
    private Path data;
    private IntegratedModels models;
    private LlamaCppRelease pinned;

    @BeforeEach
    void dataFolder() {
        data = temp.resolve("llm");
        models = new IntegratedModels(data, List.of());
        pinned = LlamaCppRelease.forThisPlatform().orElseThrow();
    }

    /** An archive of this platform's release, as llama.cpp lays it out: its server and libraries, and tools JTests leaves. */
    private Path archive(Path folder) throws IOException {
        Map<String, Object> entries = new LinkedHashMap<>();
        String in = pinned.folder();
        if (!in.isEmpty()) entries.put(in, TestPacks.FOLDER);
        entries.put(in + pinned.server(), "a server".getBytes(StandardCharsets.US_ASCII));
        entries.put(in + "llama-cli" + (pinned.platform().equals("windows") ? ".exe" : ""), "a tool JTests leaves".getBytes(StandardCharsets.US_ASCII));
        entries.put(in + "LICENSE", "llama.cpp's licence".getBytes(StandardCharsets.US_ASCII));
        if (pinned.platform().equals("windows")) {
            entries.put("ggml-cpu-haswell.dll", "a back end".getBytes(StandardCharsets.US_ASCII));
            entries.put("LICENSE-LLVM-OpenMP", "OpenMP's licence".getBytes(StandardCharsets.US_ASCII));
            return TestPacks.zip(entries, Files.createDirectories(folder).resolve(pinned.archive()));
        }
        entries.put(in + "libggml-cpu-haswell.so", "a back end".getBytes(StandardCharsets.US_ASCII));
        entries.put(in + "libllama.so.0.4.0", "a library".getBytes(StandardCharsets.US_ASCII));
        entries.put(in + "libllama.so.0", new TestPacks.Link("libllama.so.0.4.0"));
        entries.put(in + "libllama.so", new TestPacks.Link("libllama.so.0"));
        return TestPacks.tarGz(entries, Files.createDirectories(folder).resolve(pinned.archive()));
    }

    /** The pinned release, but for that archive's sum: the release a test made. */
    private void takes(Path archive) throws IOException {
        models.importer().releases = List.of(new LlamaCppRelease(pinned.build(), pinned.platform(), pinned.archive(),
                TestPacks.sha256(Files.readAllBytes(archive)), Files.size(archive), pinned.folder(), pinned.files(), pinned.licences()));
    }

    private ModelInstall.State importing(Path file) throws InterruptedException {
        assertEquals(ModelInstall.Status.RUNNING, models.startImport(file.toString()).status());
        return TestPacks.ended(models);
    }

    private List<String> dataFiles() throws IOException {
        if (!Files.exists(data)) return List.of();
        try (Stream<Path> all = Files.walk(data)) {
            return all.filter(path -> !path.equals(data)).map(path -> data.relativize(path).toString().replace('\\', '/')).sorted().toList();
        }
    }

    @Test
    void installsItsServerAndWhatItLoadsWithTheLicencesJTestsCarries() throws Exception {
        Path archive = archive(temp.resolve("Downloads"));
        assertEquals(ModelInstall.Kind.LLAMA_CPP, ModelInstall.Kind.of(archive.getFileName().toString()));
        takes(archive);
        ModelInstall.State state = importing(archive);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertEquals("Installed llama.cpp b10896, with its licences. Now import a GGUF model to run on it.", state.message());

        List<String> files = dataFiles();
        assertTrue(files.contains(pinned.server()) && files.stream().anyMatch(file -> file.contains("ggml-cpu-haswell")), files.toString());
        assertFalse(files.stream().anyMatch(file -> file.startsWith("llama-cli")), "the tools the server does not need are left: " + files);
        for (String licence : pinned.licences()) {
            try (InputStream carried = LlamaCppRelease.licence(licence)) {
                assertTrue(java.util.Arrays.equals(carried.readAllBytes(), Files.readAllBytes(data.resolve(licence))), licence);
            }
        }
        assertTrue(Files.readString(data.resolve("LICENSE")).startsWith("MIT License"), "llama.cpp's licence is JTests' copy of it");
        ModelPack installed = models.installedPack().orElseThrow();
        assertNull(installed.model());
        assertEquals("b10896", installed.llamaCpp().build());
        assertEquals(data.resolve(pinned.server()), models.server().orElseThrow());
        assertTrue(Files.isExecutable(data.resolve(pinned.server())));
        if (pinned.platform().equals("linux")) assertEquals("libllama.so.0.4.0", Files.readSymbolicLink(data.resolve("libllama.so.0")).toString());

        // then a GGUF model runs on it
        Path gguf = Files.write(temp.resolve("Downloads/Qwen3-1.7B-Q8_0.gguf"), TestPacks.MODEL);
        assertEquals(ModelInstall.Status.DONE, importing(gguf).status());
        assertTrue(models.runnable());
    }

    @Test
    void replacesAPacksLlamaCppAndKeepsItsModel() throws Exception {
        assertEquals(ModelInstall.Status.DONE, importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz"))).status());
        Path archive = archive(temp.resolve("Downloads"));
        takes(archive);
        assertEquals(ModelInstall.Status.DONE, importing(archive).status());
        List<String> files = dataFiles();
        assertTrue(files.contains("models/" + TestPacks.MODEL_FILE) && files.contains("models/Tiny-Q8_0-LICENSE"), files.toString());
        assertNull(models.installedPack().orElseThrow().model());
        assertTrue(models.runnable());
    }

    @Test
    void refusesAnArchiveThatIsNotTheReleasesItsSumDiffers() throws Exception {
        Path archive = archive(temp.resolve("Downloads"));
        ModelInstall.State state = importing(archive);
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertTrue(state.message().contains("its SHA-256 differs") && state.message().contains(pinned.page()), state.message());
        assertEquals(List.of(), dataFiles().stream().filter(file -> !file.startsWith(".")).toList(), "nothing of it is kept");
    }

    @Test
    void refusesAnotherBuildOrAnotherPlatformsArchiveSayingWhichToDownload() throws Exception {
        Path other = Files.writeString(temp.resolve("llama-b9999-bin-ubuntu-x64.tar.gz"), "another build");
        JTestsException build = assertThrows(JTestsException.class, () -> models.startImport(other.toString()));
        assertEquals("llama-b9999-bin-ubuntu-x64.tar.gz is not the llama.cpp JTests installs, build b10896: download " + pinned.archive()
                + " from https://github.com/ggml-org/llama.cpp/releases/tag/b10896.", build.getMessage());
        LlamaCppRelease elsewhere = LlamaCppRelease.PINNED.stream().filter(release -> release != pinned).findFirst().orElseThrow();
        Path wrong = Files.writeString(temp.resolve(elsewhere.archive()), "another platform's");
        JTestsException platform = assertThrows(JTestsException.class, () -> models.startImport(wrong.toString()));
        assertTrue(platform.getMessage().startsWith(elsewhere.archive() + " is llama.cpp for "), platform.getMessage());
    }

    /** The release's own archive, when setup.sh --model downloaded it: what the server needs, as the packs carried it. */
    @Test
    void takesFromTheRealArchiveTheFilesThePacksCarried() throws Exception {
        Path real = Path.of(System.getProperty("basedir", "core"), "..", "external", "downloads", pinned.archive()).toAbsolutePath().normalize();
        assumeTrue(Files.isRegularFile(real), "no " + real + ": scripts/linux/setup.sh --model downloads it");
        ModelInstall.State state = importing(real);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        ModelPack installed = models.installedPack().orElseThrow();
        if (pinned.platform().equals("linux")) {
            assertEquals(List.of("libggml-base.so", "libggml-base.so.0", "libggml.so", "libggml.so.0", "libllama-common.so", "libllama-common.so.0",
                    "libllama.so", "libllama.so.0", "libmtmd.so", "libmtmd.so.0"), List.copyOf(installed.links().keySet()));
            assertEquals(14, installed.files().keySet().stream().filter(file -> file.startsWith("libggml-cpu-")).count());
            assertTrue(installed.files().keySet().containsAll(List.of("llama-server", "libllama-server-impl.so", "libllama.so.0.4.0",
                    "libllama-common.so.0.4.0", "libmtmd.so.0.4.0", "libggml.so.0.23.0", "libggml-base.so.0.23.0")), installed.files().keySet().toString());
        }
        assertEquals(installed.files().size(), dataFiles().stream().filter(file -> !file.equals(ModelPack.MANIFEST) && !installed.links().containsKey(file)).count());
    }
}
