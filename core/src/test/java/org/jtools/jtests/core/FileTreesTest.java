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

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.nio.file.FileSystemException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class FileTreesTest {

    @TempDir
    Path temporary;

    @Test
    void aFolderGoesWithAllItHolds() throws Exception {
        Path folder = temporary.resolve("build");
        Files.createDirectories(folder.resolve("classes/org"));
        Files.writeString(folder.resolve("classes/org/A.class"), "a");
        Files.writeString(folder.resolve("B.java"), "b");
        FileTrees.delete(folder);
        assertFalse(Files.exists(folder));
    }

    @Test
    void aFolderNotThereIsNoFailure() {
        assertDoesNotThrow(() -> FileTrees.delete(temporary.resolve("none")));
    }

    @Test
    void aLinkIsDeletedNotFollowed() throws Exception {
        Path kept = Files.createDirectories(temporary.resolve("kept"));
        Files.writeString(kept.resolve("model.gguf"), "kept");
        Path folder = Files.createDirectories(temporary.resolve("staging"));
        Path linkedFolder;
        try {
            Files.createSymbolicLink(folder.resolve("link"), kept);
            linkedFolder = Files.createSymbolicLink(temporary.resolve("linked"), kept);
        } catch (UnsupportedOperationException | FileSystemException noLinks) {
            assumeTrue(false, "this file system, or this user on Windows, makes no links");
            return;
        }

        FileTrees.delete(folder);
        FileTrees.delete(linkedFolder);

        assertFalse(Files.exists(folder, LinkOption.NOFOLLOW_LINKS));
        assertFalse(Files.exists(linkedFolder, LinkOption.NOFOLLOW_LINKS));
        assertEquals("kept", Files.readString(kept.resolve("model.gguf")));
        assertTrue(Files.isDirectory(kept));
    }
}
