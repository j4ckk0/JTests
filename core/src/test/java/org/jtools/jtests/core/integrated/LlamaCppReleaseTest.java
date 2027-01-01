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

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** The llama.cpp release JTests installs, said twice: in the program, and in externals.conf for the build. */
class LlamaCppReleaseTest {

    private static final Path ROOT = Path.of(System.getProperty("basedir", "core"), "..").toAbsolutePath().normalize();

    @Test
    void isTheReleaseExternalsConfNames() throws Exception {
        Map<String, String> externals = ModelPackBuild.externals(ROOT.resolve("externals.conf"));
        Map<String, String> byPlatform = Map.of("linux", "LLM_LINUX", "windows", "LLM_WINDOWS");
        assertEquals(2, LlamaCppRelease.PINNED.size());
        for (LlamaCppRelease release : LlamaCppRelease.PINNED) {
            assertEquals(externals.get(byPlatform.get(release.platform())), release.url(), release.platform());
            assertEquals(release.build(), ModelPackBuild.release(release.url()));
            assertTrue(externals.get("LLM_LICENSE").contains("/" + release.build() + "/"), "llama.cpp's licence is the build's");
        }
    }

    /** The licence texts JTests carries are those setup.sh downloaded from the addresses externals.conf names. */
    @Test
    void carriesTheLicencesSetupDownloaded() throws Exception {
        Map<String, String> downloaded = Map.of("LICENSE", "llm-LICENSE", "LICENSE-cpp-httplib", "llm-LICENSE-cpp-httplib",
                "LICENSE-jsonhpp", "llm-LICENSE-jsonhpp", "LICENSE-BoringSSL", "llm-LICENSE-BoringSSL");
        for (LlamaCppRelease release : LlamaCppRelease.PINNED) {
            for (String licence : release.licences()) {
                try (InputStream carried = LlamaCppRelease.licence(licence)) {
                    byte[] text = carried.readAllBytes();
                    assertTrue(text.length > 500, licence);
                    Path setup = ROOT.resolve("external/dist").resolve(downloaded.get(licence));
                    if (Files.isRegularFile(setup)) assertArrayEquals(Files.readAllBytes(setup), text, licence);
                }
            }
        }
        assumeTrue(Files.isDirectory(ROOT.resolve("external/dist")), "no external/dist: scripts/linux/setup.sh --model downloads the licences");
    }

    @Test
    void readsAnArchivesNameAsARelease() {
        assertTrue(LlamaCppRelease.isArchiveName("llama-b10896-bin-ubuntu-x64.tar.gz"));
        assertTrue(LlamaCppRelease.isArchiveName("llama-b10896-bin-win-cpu-x64.zip"));
        assertEquals(ModelInstall.Kind.PACK, ModelInstall.Kind.of("jtests-1.2.0-model-qwen3-1.7b-linux.tar.gz"));
        assertEquals(ModelInstall.Kind.LLAMA_CPP, ModelInstall.Kind.of("llama-b9999-bin-macos-arm64.tar.gz"), "refused once named, saying which to take");
    }

    @Test
    void writesAndReadsTheManifestOfLlamaCppAlone() {
        ModelPack alone = new ModelPack("1.5.0", "linux", null, new ModelPack.LlamaCpp("b10896", "llama-server", "LICENSE",
                "https://github.com/ggml-org/llama.cpp/releases/tag/b10896"), List.of("LICENSE"),
                Map.of("llama-server", "0".repeat(64), "LICENSE", "1".repeat(64)), Map.of());
        ModelPack read = ModelPack.read(alone.json());
        assertNull(read.model());
        assertEquals("", read.modelName());
        assertEquals(List.of("LICENSE", "llama-server"), read.llamaCppPaths());
        assertTrue(!alone.json().contains("\"model\""), alone.json());
    }
}
