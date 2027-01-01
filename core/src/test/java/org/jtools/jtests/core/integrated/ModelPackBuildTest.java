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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * The build's side of a pack (app/pom.xml, profile dist-model, runs {@link ModelPackBuild}): a manifest per platform
 * from the folders the build gathered, llama.cpp's release and the model's source read in externals.conf, the model
 * checked against its MODEL_SHA256 — and the pack it describes, archived as the assembly does, imported.
 */
class ModelPackBuildTest {

    @TempDir
    Path temp;

    private Path externals(String modelSum) throws Exception {
        return Files.writeString(temp.resolve("externals.conf"), String.join("\n",
                "# the project's externals",
                "LLM_LINUX=https://github.com/ggml-org/llama.cpp/releases/download/b10896/llama-b10896-bin-ubuntu-x64.tar.gz",
                "LLM_WINDOWS=https://github.com/ggml-org/llama.cpp/releases/download/b10896/llama-b10896-bin-win-cpu-x64.zip",
                "MODEL=https://huggingface.co/Example/Tiny-GGUF/resolve/main/" + TestPacks.MODEL_FILE,
                "MODEL_SHA256=" + modelSum, ""), StandardCharsets.UTF_8);
    }

    @Test
    void writesEachPlatformsManifestThatTheImportAccepts() throws Exception {
        Path model = Files.write(temp.resolve("model.gguf"), TestPacks.MODEL);
        Path linux = TestPacks.stage(temp.resolve("pack/" + TestPacks.here()), TestPacks.here(), true);
        Path windows = TestPacks.stage(temp.resolve("pack/" + TestPacks.elsewhere()), TestPacks.elsewhere(), false);
        ModelPackBuild.main(new String[] {externals(TestPacks.sha256(TestPacks.MODEL)).toString(), "1.2.1", "Tiny", model.toString(),
                TestPacks.MODEL_FILE, TestPacks.here() + "=" + linux, TestPacks.elsewhere() + "=" + windows});

        ModelPack written = ModelPack.read(Files.readString(linux.resolve(ModelPack.MANIFEST)));
        assertEquals(TestPacks.here(), written.platform());
        assertEquals("b10896", written.llamaCpp().build());
        assertEquals("https://github.com/ggml-org/llama.cpp/releases/tag/b10896", written.llamaCpp().source());
        assertEquals("https://huggingface.co/Example/Tiny-GGUF", written.model().source());
        assertEquals("1.2.1", written.jtests());
        assertEquals(TestPacks.elsewhere(), ModelPack.read(Files.readString(windows.resolve(ModelPack.MANIFEST))).platform());

        // archived as the assembly does — llm/, what the folder holds with its manifest, the model beside — and imported
        Path archive = TestPacks.tarGz(TestPacks.entries(linux, Files.readString(linux.resolve(ModelPack.MANIFEST))), temp.resolve("pack.tar.gz"));
        IntegratedModels models = new IntegratedModels(temp.resolve("data/llm"), List.of());
        models.startImport(archive.toString());
        ModelInstall.State state = TestPacks.ended(models);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertEquals("Tiny-Q8_0.gguf", models.resolve("").name());
    }

    @Test
    void refusesAModelOtherThanTheOneExternalsConfChecked() throws Exception {
        Path model = Files.write(temp.resolve("model.gguf"), TestPacks.MODEL);
        Path linux = TestPacks.stage(temp.resolve("pack/linux"), "linux", true);
        IllegalStateException other = assertThrows(IllegalStateException.class, () -> ModelPackBuild.main(new String[] {
                externals("0".repeat(64)).toString(), "1.2.1", "Tiny", model.toString(), TestPacks.MODEL_FILE, "linux=" + linux}));
        assertTrue(other.getMessage().contains("is not the model externals.conf names"), other.getMessage());
        IllegalStateException renamed = assertThrows(IllegalStateException.class, () -> ModelPackBuild.main(new String[] {
                externals(TestPacks.sha256(TestPacks.MODEL)).toString(), "1.2.1", "Tiny", model.toString(), "Other.gguf", "linux=" + linux}));
        assertTrue(renamed.getMessage().contains("externals.conf's MODEL is not Other.gguf"), renamed.getMessage());
    }
}
