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
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A model imported into JTests' data folder: a model pack checked against its manifest, then unpacked there with its
 * licences — or refused, nothing of it left —; a GGUF model of the user's, checked to be one, copied beside, once a
 * pack brought llama.cpp; an import cancelled half way.
 */
class ModelInstallTest {

    @TempDir
    Path temp;
    private Path data;
    private IntegratedModels models;
    private final AtomicInteger serverStops = new AtomicInteger();

    @BeforeEach
    void dataFolder() {
        data = temp.resolve("llm");
        models = new IntegratedModels(data, List.of());
        models.whenChanging(serverStops::incrementAndGet);
    }

    /** The import started, then its end; a small file may be imported already as its start is told. */
    private ModelInstall.State importing(Path file) throws InterruptedException {
        assertNotEquals(ModelInstall.Status.IDLE, models.startImport(file.toString()).status(), "started");
        return TestPacks.ended(models);
    }

    private Map<String, Object> entries(String platform) throws IOException {
        Path stage = TestPacks.stage(Files.createTempDirectory(temp, "stage-" + platform), platform, true);
        return TestPacks.entries(stage, TestPacks.manifest(stage, platform).json());
    }

    /** What the data folder holds, by path, links marked: what a refused import must leave as it was. */
    private List<String> dataFiles() throws IOException {
        if (!Files.exists(data)) return List.of();
        try (Stream<Path> all = Files.walk(data)) {
            return all.filter(path -> !path.equals(data)).map(path -> data.relativize(path).toString().replace('\\', '/')
                    + (Files.isSymbolicLink(path) ? " -> link" : "")).sorted().toList();
        }
    }

    @Test
    void unpacksAPackIntoTheDataFolderWithItsLicences() throws Exception {
        ModelInstall.State state = importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz")));
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertEquals("Tiny-Q8_0.gguf", state.model());
        assertTrue(state.message().contains("Tiny") && state.message().contains("b10896"), state.message());

        assertEquals(List.of("LICENSE", "jtests-model-pack.json", "libllama.so -> link", "libllama.so.0 -> link", "libllama.so.0.4.0",
                IntegratedModels.serverName(), "models", "models/Tiny-Q8_0-LICENSE", "models/Tiny-Q8_0.gguf"), dataFiles());
        assertEquals("libllama.so.0.4.0", Files.readSymbolicLink(data.resolve("libllama.so.0")).toString());
        assertTrue(Files.isExecutable(data.resolve(IntegratedModels.serverName())));
        assertEquals(data.resolve(IntegratedModels.serverName()), models.server().orElseThrow());
        assertEquals("b10896", models.installedPack().orElseThrow().llamaCpp().build());
        IntegratedModel tiny = models.models().getFirst();
        assertEquals("Tiny-Q8_0.gguf", tiny.name());
        assertEquals(data.resolve("models/Tiny-Q8_0-LICENSE"), tiny.licence());
        assertFalse(tiny.carried());
        assertTrue(models.runnable());
        assertEquals(1, serverStops.get(), "the server stopped before the files were moved in");
    }

    @Test
    void importsAZipPackToo() throws Exception {
        Path stage = TestPacks.stage(temp.resolve("stage"), TestPacks.here(), false);
        Path zip = TestPacks.zip(TestPacks.entries(stage, TestPacks.manifest(stage, TestPacks.here()).json()), temp.resolve("tiny.zip"));
        ModelInstall.State state = importing(zip);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertTrue(Files.isRegularFile(data.resolve("models/Tiny-Q8_0.gguf")));
        assertTrue(Files.isExecutable(data.resolve(IntegratedModels.serverName())), "the server runs, whatever a zip says of modes");
    }

    @Test
    void replacesThePreviousPacksLlamaCppAndKeepsItsModels() throws Exception {
        importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz")));
        Files.writeString(data.resolve("models/Mine.gguf"), "GGUF mine");
        Path stage = TestPacks.stage(temp.resolve("stage-2"), TestPacks.here(), true);
        Files.delete(stage.resolve("libllama.so"));
        ModelInstall.State state = importing(TestPacks.tarGz(TestPacks.entries(stage, TestPacks.manifest(stage, TestPacks.here()).json()),
                temp.resolve("tiny-2.tar.gz")));
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertFalse(Files.exists(data.resolve("libllama.so"), java.nio.file.LinkOption.NOFOLLOW_LINKS), "the old pack's llama.cpp went");
        assertTrue(Files.exists(data.resolve("models/Mine.gguf")), "the models stay");
    }

    @Test
    void putsThePreviousPackBackWhenItsInstallFailsHalfWay() throws Exception {
        assumeTrue(FileSystems.getDefault().supportedFileAttributeViews().contains("posix"), "a folder made read-only");
        importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz")));
        // the model removed, its folder read-only: the second pack's llama.cpp moves in, then its model cannot
        Files.delete(data.resolve("models/Tiny-Q8_0.gguf"));
        Files.delete(data.resolve("models/Tiny-Q8_0-LICENSE"));
        Path stage = TestPacks.stage(temp.resolve("stage-2"), TestPacks.here(), true);
        Files.writeString(stage.resolve(IntegratedModels.serverName()), "#!/bin/sh\necho the second llama-server\n");
        Path second = TestPacks.tarGz(TestPacks.entries(stage, TestPacks.manifest(stage, TestPacks.here()).json()), temp.resolve("second.tar.gz"));
        List<String> before = dataFiles();
        String server = Files.readString(data.resolve(IntegratedModels.serverName()));
        String manifest = Files.readString(data.resolve(ModelPack.MANIFEST));
        Path modelsFolder = data.resolve("models");
        Files.setPosixFilePermissions(modelsFolder, PosixFilePermissions.fromString("r-xr-xr-x"));
        try {
            assumeTrue(!Files.isWritable(modelsFolder), "a folder this user cannot write: not root");
            ModelInstall.State state = importing(second);
            assertEquals(ModelInstall.Status.FAILED, state.status(), state.message());
            assertTrue(state.message().contains("models/Tiny-Q8_0"), "the model's move failed, after llama.cpp's: " + state.message());
        } finally {
            Files.setPosixFilePermissions(modelsFolder, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
        assertEquals(before, dataFiles(), "the first pack's files as they were, the second's taken out, nothing aside left");
        assertEquals(server, Files.readString(data.resolve(IntegratedModels.serverName())), "the first pack's server put back");
        assertEquals(manifest, Files.readString(data.resolve(ModelPack.MANIFEST)), "and its manifest");
        assertEquals("libllama.so.0.4.0", Files.readSymbolicLink(data.resolve("libllama.so.0")).toString(), "and its links");
    }

    @Test
    void refusesAPackForAnotherPlatformBeforeUnpackingIt() throws Exception {
        Map<String, Object> entries = entries(TestPacks.elsewhere());
        // the manifest first, as a zip reads it: the import stops there
        ModelInstall.State state = importing(TestPacks.zip(entries, temp.resolve("other.zip")));
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertTrue(state.message().startsWith("This model pack is for "), state.message());
        assertEquals(List.of(), dataFiles(), "nothing of it left");
    }

    @Test
    void refusesAFileTheManifestNamesThatIsMissing() throws Exception {
        Map<String, Object> entries = entries(TestPacks.here());
        entries.remove("llm/LICENSE");
        ModelInstall.State state = importing(TestPacks.tarGz(entries, temp.resolve("missing.tar.gz")));
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertEquals("This is not a model pack JTests can import: LICENSE, which its manifest names, is missing.", state.message());
        assertEquals(List.of(), dataFiles());
    }

    @Test
    void refusesAFileWhoseShaDiffers() throws Exception {
        Map<String, Object> entries = entries(TestPacks.here());
        entries.put("llm/models/" + TestPacks.MODEL_FILE, "GGUF other weights".getBytes(StandardCharsets.UTF_8));
        ModelInstall.State state = importing(TestPacks.tarGz(entries, temp.resolve("changed.tar.gz")));
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertTrue(state.message().contains("models/Tiny-Q8_0.gguf is not the file its manifest names: its SHA-256 differs"), state.message());
        assertEquals(List.of(), dataFiles());
    }

    @Test
    void refusesWhatTheManifestDoesNotNameOrWhatLeavesTheFolder() throws Exception {
        Map<String, Object> extra = entries(TestPacks.here());
        extra.put("llm/run-me.sh", "#!/bin/sh".getBytes(StandardCharsets.UTF_8));
        assertTrue(importing(TestPacks.tarGz(extra, temp.resolve("extra.tar.gz"))).message().contains("run-me.sh, which its manifest does not name"));

        Map<String, Object> outside = entries(TestPacks.here());
        outside.put("llm/../escaped", "x".getBytes(StandardCharsets.UTF_8));
        assertTrue(importing(TestPacks.tarGz(outside, temp.resolve("outside.tar.gz"))).message().contains("not a plain path inside the pack"));
        assertFalse(Files.exists(temp.resolve("escaped")));

        Map<String, Object> link = entries(TestPacks.here());
        link.put("llm/libllama.so", new TestPacks.Link("../../etc/passwd"));
        assertEquals(ModelInstall.Status.FAILED, importing(TestPacks.tarGz(link, temp.resolve("link.tar.gz"))).status());
        assertEquals(List.of(), dataFiles());
    }

    @Test
    void refusesWhatIsNotAPack() throws Exception {
        Path notGzip = Files.writeString(temp.resolve("notes.tar.gz"), "plain text");
        assertTrue(importing(notGzip).message().contains("is not a tar.gz archive"));
        Map<String, Object> noManifest = entries(TestPacks.here());
        noManifest.remove("llm/" + ModelPack.MANIFEST);
        assertTrue(importing(TestPacks.tarGz(noManifest, temp.resolve("bare.tar.gz"))).message().contains("holds no llm/jtests-model-pack.json"));
        JTestsException other = assertThrows(JTestsException.class, () -> models.startImport(Files.writeString(temp.resolve("notes.txt"), "x").toString()));
        assertTrue(other.getMessage().contains("neither a model pack (.tar.gz, .zip), llama.cpp's release archive, nor a GGUF model (.gguf)"), other.getMessage());
        assertThrows(JTestsException.class, () -> models.startImport(temp.resolve("nowhere.gguf").toString()));
        assertThrows(JTestsException.class, () -> models.startImport("relative/model.gguf"));
    }

    @Test
    void importsAGgufOnceAPackBroughtLlamaCpp() throws Exception {
        Path gguf = Files.write(temp.resolve("My Model.Q4.gguf"), "GGUF\3\0\0\0my weights".getBytes(StandardCharsets.ISO_8859_1));
        JTestsException noLlama = assertThrows(JTestsException.class, () -> models.startImport(gguf.toString()));
        assertTrue(noLlama.getMessage().contains("import llama-b10896-bin-"), noLlama.getMessage());

        importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz")));
        Path notGguf = Files.writeString(temp.resolve("fake.gguf"), "not a model");
        JTestsException refused = assertThrows(JTestsException.class, () -> models.startImport(notGguf.toString()));
        assertEquals("fake.gguf is not a GGUF model: its file does not begin with \"GGUF\".", refused.getMessage());

        ModelInstall.State state = importing(gguf);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertEquals("My_Model.Q4.gguf", state.model());
        assertTrue(state.message().contains("whose licence allows your use"), state.message());
        IntegratedModel mine = models.resolve("My_Model.Q4.gguf");
        assertNull(mine.licence(), "a file of the user's own comes with no licence of JTests'");
        Path sameName = Files.write(Files.createDirectories(temp.resolve("mine")).resolve(TestPacks.MODEL_FILE), "GGUF my own".getBytes(StandardCharsets.US_ASCII));
        assertEquals(ModelInstall.Status.DONE, importing(sameName).status());
        assertNull(models.resolve(TestPacks.MODEL_FILE).licence(), "the pack's licence went with the pack's model it replaced");
        assertFalse(Files.list(data.resolve("models")).anyMatch(file -> file.getFileName().toString().endsWith(".part")));
        JTestsException twice = assertThrows(JTestsException.class, () -> models.startImport(mine.file().toString()));
        assertTrue(twice.getMessage().contains("imported already"));
    }

    @Test
    void cancelsAnImportHalfWayAndKeepsNothing() throws Exception {
        importing(TestPacks.pack(temp.resolve("stage"), temp.resolve("tiny.tar.gz")));
        byte[] big = new byte[5 << 20];
        System.arraycopy("GGUF".getBytes(StandardCharsets.US_ASCII), 0, big, 0, 4);
        Path gguf = Files.write(temp.resolve("Big.gguf"), big);
        CountDownLatch reached = new CountDownLatch(1), release = new CountDownLatch(1);
        models.importer().afterChunk = () -> {
            reached.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException stop) {
                Thread.currentThread().interrupt();
            }
        };
        models.startImport(gguf.toString());
        assertTrue(reached.await(10, TimeUnit.SECONDS));
        assertEquals(ModelInstall.Status.RUNNING, models.importState().status());
        assertTrue(models.importState().done() > 0 && models.importState().total() == big.length, models.importState().toString());
        JTestsException busy = assertThrows(JTestsException.class, () -> models.startImport(gguf.toString()));
        assertTrue(busy.getMessage().contains("under way"));
        models.cancelImport();
        release.countDown();
        assertEquals(ModelInstall.Status.CANCELLED, TestPacks.ended(models).status());
        assertEquals(List.of("Tiny-Q8_0-LICENSE", "Tiny-Q8_0.gguf"), Files.list(data.resolve("models")).map(file -> file.getFileName().toString()).sorted().toList());
    }
}
