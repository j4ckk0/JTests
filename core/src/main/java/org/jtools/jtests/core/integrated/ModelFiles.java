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

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.Arrays;
import java.util.Locale;

/** What an integrated model's files need wherever they come from — an import, a download, a pack built: a GGUF recognised, modes, names, sizes. */
final class ModelFiles {

    private static final byte[] GGUF_MAGIC = {'G', 'G', 'U', 'F'};

    private ModelFiles() {}

    /** Whether a file begins as a GGUF model does: "GGUF". */
    static boolean isGguf(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return Arrays.equals(in.readNBytes(GGUF_MAGIC.length), GGUF_MAGIC);
        } catch (IOException unreadable) {
            return false;
        }
    }

    /** Marks a file executable for everyone who may read it, where the file system has modes: llama.cpp's server and libraries. */
    static void makeExecutable(Path file) throws IOException {
        if (FileSystems.getDefault().supportedFileAttributeViews().contains("posix")) {
            Files.setPosixFilePermissions(file, PosixFilePermissions.fromString("rwxr-xr-x"));
        }
    }

    /** A model's name in {@code models/}: its file's, every character a file system might read otherwise replaced. */
    static String modelName(String fileName) {
        String stem = fileName.substring(0, fileName.length() - IntegratedModels.GGUF.length()).replaceAll("[^A-Za-z0-9._+-]", "_");
        while (stem.startsWith(".")) stem = stem.substring(1);
        if (stem.isEmpty()) stem = "model";
        return stem + IntegratedModels.GGUF;
    }

    static String gigabytes(long bytes) { return String.format(Locale.ROOT, "%.1f GB", bytes / 1e9); }
}
