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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where the integrated models are found — JTests' data folder, and a with-model distribution's llm/ — which one an
 * empty choice runs, and what may be removed: an imported model with its licence, its server stopped first; never a
 * distribution's.
 */
class IntegratedModelsTest {

    @TempDir
    Path temp;

    /** A with-model distribution's llm/, as JTests 1.2 carries it. */
    private Path distribution() throws Exception {
        Path llm = Files.createDirectories(temp.resolve("jtests-1.2.0/llm"));
        Path server = Files.writeString(llm.resolve(IntegratedModels.serverName()), "#!/bin/sh\n");
        ModelFiles.makeExecutable(server);
        Files.write(llm.resolve("model.gguf"), TestPacks.MODEL);
        Files.writeString(llm.resolve("model-LICENSE"), "Apache License 2.0");
        // and a pack unpacked there by hand: its models/
        Files.createDirectories(llm.resolve("models"));
        Files.write(llm.resolve("models/ByHand.gguf"), TestPacks.MODEL);
        return llm;
    }

    @Test
    void findsAWithModelDistributionsModelAndTheImportedOnes() throws Exception {
        Path carried = distribution();
        Path data = temp.resolve("data/llm");
        IntegratedModels models = new IntegratedModels(data, List.of(carried));
        assertEquals(carried.resolve(IntegratedModels.serverName()), models.server().orElseThrow());
        assertTrue(models.runnable());
        assertEquals("model.gguf", models.resolve("").name(), "an empty choice runs the distribution's, as in 1.2");

        Files.createDirectories(data.resolve("models"));
        Files.write(data.resolve("models/b.gguf"), TestPacks.MODEL);
        Files.write(data.resolve("models/A.gguf"), TestPacks.MODEL);
        Files.writeString(data.resolve("models/A-LICENSE"), "MIT");
        Files.write(data.resolve("models/.c.gguf.part"), TestPacks.MODEL);
        Files.writeString(data.resolve("models/notes.txt"), "not a model");
        assertEquals(List.of("model.gguf", "ByHand.gguf", "A.gguf", "b.gguf"), models.models().stream().map(IntegratedModel::name).toList());
        assertTrue(models.resolve("ByHand.gguf").carried(), "a pack unpacked by hand beside the jar is the program's");
        IntegratedModel a = models.resolve("A.gguf");
        assertEquals(data.resolve("models/A-LICENSE"), a.licence());
        assertTrue(models.resolve("model.gguf").carried());
        assertEquals(carried.resolve("model-LICENSE"), models.resolve("model.gguf").licence());

        // a pack's llama.cpp in the data folder runs them all
        Path server = Files.writeString(data.resolve(IntegratedModels.serverName()), "#!/bin/sh\n");
        ModelFiles.makeExecutable(server);
        assertEquals(server, models.server().orElseThrow());
        JTestsException gone = assertThrows(JTestsException.class, () -> models.resolve("Z.gguf"));
        assertTrue(gone.getMessage().contains("not there any more"));
    }

    @Test
    void aJTestsWithoutAModelHasNothingToRun() {
        IntegratedModels models = new IntegratedModels(temp.resolve("llm"), List.of(temp.resolve("nowhere")));
        assertTrue(models.server().isEmpty());
        assertFalse(models.runnable());
        JTestsException none = assertThrows(JTestsException.class, () -> models.resolve(""));
        assertTrue(none.getMessage().contains("import llama.cpp, then a GGUF model"), none.getMessage());
    }

    @Test
    void removesAnImportedModelWithItsLicenceNeverADistributions() throws Exception {
        Path data = temp.resolve("llm");
        IntegratedModels models = new IntegratedModels(data, List.of(distribution()));
        AtomicInteger stops = new AtomicInteger();
        models.whenChanging(stops::incrementAndGet);
        Files.createDirectories(data.resolve("models"));
        Files.write(data.resolve("models/A.gguf"), TestPacks.MODEL);
        Files.writeString(data.resolve("models/A-LICENSE"), "MIT");

        models.remove("A.gguf");
        assertEquals(1, stops.get(), "its server stopped first");
        assertFalse(Files.exists(data.resolve("models/A.gguf")) || Files.exists(data.resolve("models/A-LICENSE")));
        assertTrue(assertThrows(JTestsException.class, () -> models.remove("model.gguf")).getMessage().contains("comes with this JTests"));
        assertTrue(assertThrows(JTestsException.class, () -> models.remove("../model.gguf")).getMessage().contains("No integrated model is named"));
        assertEquals(List.of("model.gguf", "ByHand.gguf"), models.models().stream().map(IntegratedModel::name).toList());
    }

    @Test
    void theChooserShowsFoldersAndImportableFilesOnly() throws Exception {
        Path downloads = Files.createDirectories(temp.resolve("Downloads"));
        Files.createDirectories(downloads.resolve("sub"));
        Files.createDirectories(downloads.resolve(".hidden"));
        Files.writeString(downloads.resolve("pack.tar.gz"), "x");
        Files.writeString(downloads.resolve("Pack.ZIP"), "x");
        Files.writeString(downloads.resolve("model.gguf"), "GGUF");
        Files.writeString(downloads.resolve("photo.png"), "x");
        ImportableFiles.Listing listing = new IntegratedModels(temp.resolve("llm"), List.of()).browse(downloads.toString());
        assertEquals(downloads.toString(), listing.folder());
        assertEquals(temp.toString(), listing.parent());
        assertEquals(List.of(new ImportableFiles.Folder("sub", downloads.resolve("sub").toString())), listing.folders());
        assertEquals(List.of("model.gguf GGUF", "pack.tar.gz PACK", "Pack.ZIP PACK"),
                listing.files().stream().map(file -> file.name() + " " + file.kind()).toList());
        assertEquals(downloads.resolve("pack.tar.gz").toString(), listing.files().get(1).path());
        assertFalse(listing.roots().isEmpty());
        assertEquals(downloads.toString(), ImportableFiles.list(downloads.resolve("photo.png").toString()).folder(), "a file named: its folder");
        assertEquals(downloads.toString(), ImportableFiles.list(downloads.resolve("models/not-yet/Qwen").toString()).folder(),
                "a path typed in part: the nearest folder above it that exists");
    }

    @Test
    void opensTheDownloadsFolderTheDesktopNamesInItsLanguage() throws Exception {
        Path home = Files.createDirectories(temp.resolve("home"));
        assertEquals(home, ImportableFiles.downloads(home), "no downloads folder: the home folder");
        Files.createDirectories(home.resolve("Downloads"));
        assertEquals(home.resolve("Downloads"), ImportableFiles.downloads(home));
        Path french = Files.createDirectories(home.resolve("Téléchargements"));
        Files.createDirectories(home.resolve(".config"));
        Files.writeString(home.resolve(".config/user-dirs.dirs"), "# written by xdg-user-dirs-update\nXDG_DESKTOP_DIR=\"$HOME/Bureau\"\nXDG_DOWNLOAD_DIR=\"$HOME/Téléchargements\"\n");
        assertEquals(french, ImportableFiles.downloads(home), "the one the desktop names");
    }
}
