package org.jtools.jtests.core.integrated;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.workbench.RunnableParts.Platform;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A model pack's manifest as the build writes it and the import reads it — the same class both ways —, the manifests
 * the import refuses, and the tar reader it relies on.
 */
class ModelPackTest {

    @TempDir
    Path temp;

    @Test
    void theBuildWritesWhatTheImportReads() throws Exception {
        Path stage = TestPacks.stage(temp.resolve("llm"), "linux", true);
        ModelPack pack = TestPacks.manifest(stage, "linux");
        assertEquals(pack, ModelPack.read(pack.json()));
        assertEquals("Tiny-Q8_0.gguf", pack.modelName());
        assertEquals("models/Tiny-Q8_0-LICENSE", pack.model().licence());
        assertEquals(List.of("LICENSE", "models/Tiny-Q8_0-LICENSE"), pack.licences());
        assertEquals(Map.of("libllama.so", "libllama.so.0", "libllama.so.0", "libllama.so.0.4.0"), pack.links());
        assertEquals(TestPacks.sha256(TestPacks.MODEL), pack.files().get("models/Tiny-Q8_0.gguf"));
        assertEquals(List.of("LICENSE", "libllama.so.0.4.0", IntegratedModels.serverName(), "libllama.so", "libllama.so.0"), pack.llamaCppPaths());
        String json = pack.json();
        assertTrue(json.contains("\"format\": \"jtests-model-pack\"") && json.contains("\"build\": \"b10896\""), json);
    }

    @Test
    void refusesAPackForAnotherPlatform() throws Exception {
        ModelPack windows = TestPacks.manifest(TestPacks.stage(temp.resolve("llm"), "windows", false), "windows");
        JTestsException refused = assertThrows(JTestsException.class, () -> windows.checkPlatform(Platform.LINUX_X64));
        assertEquals("This model pack is for Windows x64, and this JTests runs on Linux x64: take the pack made for Linux x64.", refused.getMessage());
        windows.checkPlatform(Platform.WINDOWS_X64);
    }

    @Test
    void refusesWhatIsNotAManifestItReads() throws Exception {
        String good = TestPacks.manifest(TestPacks.stage(temp.resolve("llm"), "linux", true), "linux").json();
        assertRefused("not JSON", "{");
        assertRefused("does not say \"format\"", "{\"format\": \"jtests\"}");
        assertRefused("made for a newer JTests", good.replace("\"formatVersion\": 1", "\"formatVersion\": 2"));
        assertRefused("not a plain path inside the pack", good.replace("\"LICENSE\": \"", "\"../LICENSE\": \""));
        assertRefused("a SHA-256 that is not one", good.replaceFirst("\"LICENSE\": \"[0-9a-f]{64}\"", "\"LICENSE\": \"abc\""));
        assertRefused("names libllama.so.0.4.0, which it does not hold", good.replace("\"libllama.so.0.4.0\": \"", "\"libllama.so.9\": \""));
        assertRefused("is not a .gguf file of its models/ folder", good.replace("\"file\": \"models/Tiny-Q8_0.gguf\"", "\"file\": \"Tiny-Q8_0.gguf\""));
        assertRefused("names " + IntegratedModels.serverName() + " without giving its SHA-256",
                good.replaceFirst("\"" + IntegratedModels.serverName() + "\": \"[0-9a-f]{64}\",?", ""));
    }

    private static void assertRefused(String why, String manifest) {
        JTestsException refused = assertThrows(JTestsException.class, () -> ModelPack.read(manifest));
        assertTrue(refused.getMessage().contains(why), refused.getMessage());
    }

    @Test
    void readsATarsFilesFoldersLinksAndLongNames() throws Exception {
        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put("llm/", TestPacks.FOLDER);
        entries.put("llm/a-file", "content".getBytes(StandardCharsets.UTF_8));
        entries.put("llm/a-link", new TestPacks.Link("a-file"));
        String longName = "llm/" + "a-name-longer-than-a-ustar-header-holds-".repeat(3) + "end";
        entries.put(longName, new byte[1000]);
        Path archive = TestPacks.tarGz(entries, temp.resolve("entries.tar.gz"));
        List<String> read = new ArrayList<>();
        ArchiveIn.readTarGz(archive, (entry, content) -> read.add(entry.type() + " " + entry.path() + " " + entry.size()
                + " " + new String(content.readAllBytes(), StandardCharsets.UTF_8).length() + " " + entry.linkTarget()), (done, total) -> {});
        assertEquals(List.of("FOLDER llm/ 0 0 ", "FILE llm/a-file 7 7 ", "LINK llm/a-link 0 0 a-file", "FILE " + longName + " 1000 1000 "), read);
    }

    @Test
    void refusesATarThatIsNot() throws Exception {
        byte[] garbage = new byte[1024];
        garbage[0] = 'x';
        Path archive = temp.resolve("garbage.tar.gz");
        try (var out = new java.util.zip.GZIPOutputStream(Files.newOutputStream(archive))) {
            out.write(garbage);
        }
        JTestsException refused = assertThrows(JTestsException.class, () -> ArchiveIn.readTarGz(archive, (entry, content) -> {}, (done, total) -> {}));
        assertTrue(refused.getMessage().contains("checksum"), refused.getMessage());
        assertEquals(1000, untar(TestPacks.tarGz(Map.of("llm/x", new byte[1000]), temp.resolve("one.tar.gz"))).length, "a tar the test writer makes is one");
    }

    /** The one file of a tar.gz, read without JTests' reader: the system's view of what the test writer makes. */
    private static byte[] untar(Path archive) throws IOException {
        try (var in = new GZIPInputStream(Files.newInputStream(archive))) {
            byte[] all = in.readAllBytes();
            ByteArrayOutputStream content = new ByteArrayOutputStream();
            int size = Integer.parseInt(new String(all, 124, 11, StandardCharsets.US_ASCII), 8);
            new ByteArrayInputStream(all, 512, size).transferTo(content);
            return content.toByteArray();
        }
    }
}
