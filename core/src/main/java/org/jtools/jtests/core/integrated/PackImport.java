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
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import org.jtools.jtests.core.workbench.RunnableParts.Platform;

/**
 * A model pack imported: its archive unpacked, as it streams, into a folder of its own inside the data folder
 * ({@value #STAGING}), each file's SHA-256 computed on the way; then checked whole against its manifest — this
 * platform's, every file it names there with its sum, no other, its links naming files beside them, its model a GGUF —;
 * then moved into place, the llama.cpp of the pack imported before replaced, its models kept. Only the archive's
 * {@code llm/} folder is read: a pack is that folder, which a person may also unpack by hand beside a JTests' jar.
 */
final class PackImport {

    /** The folder a pack is unpacked into before its checks: nothing in it is looked for as a model. */
    static final String STAGING = ".importing";
    /** The folder a pack holds everything in. */
    static final String ROOT = "llm/";
    /** The largest manifest read: far more than any pack's. */
    private static final int MAX_MANIFEST = 1 << 20;

    private final ModelImport job;
    private final IntegratedModels models;
    private final Path archive;
    private final Path staging;
    private ModelPack manifest;
    private String manifestText;
    /** What was unpacked: each file's SHA-256, each link's target, by path in the pack. */
    private final Map<String, String> sums = new TreeMap<>(), links = new TreeMap<>();
    private final Set<String> folders = new HashSet<>();

    PackImport(ModelImport job, IntegratedModels models, Path archive) {
        this.job = job;
        this.models = models;
        this.archive = archive;
        this.staging = models.folder().resolve(STAGING);
    }

    /** Unpacks, checks and installs the pack: its manifest, once it is in place. */
    ModelPack run() throws IOException {
        ModelImport.deleteTree(staging);   // what an import cut short by the program's end left
        Files.createDirectories(staging);
        try {
            String step = "Unpacking " + archive.getFileName();
            ArchiveIn.Progress progress = (done, total) -> job.progress(step, done, total);
            if (archive.getFileName().toString().toLowerCase(java.util.Locale.ROOT).endsWith(".zip")) {
                ArchiveIn.readZip(archive, ROOT + ModelPack.MANIFEST, this::entry, progress);
            } else {
                ArchiveIn.readTarGz(archive, this::entry, progress);
            }
            job.checkCancelled();
            check();
            install();
            return manifest;
        } finally {
            ModelImport.deleteTree(staging);
        }
    }

    /** One entry of the archive: unpacked into the staging folder, its path checked first. */
    private void entry(ArchiveIn.Entry entry, InputStream content) throws IOException {
        job.checkCancelled();
        String path = inPack(entry.path());
        if (path == null) return;
        switch (entry.type()) {
            case FOLDER -> {
                if (folders.add(path)) Files.createDirectories(staging.resolve(path));
            }
            case LINK -> {
                if (manifest != null && !manifest.links().containsKey(path)) throw ArchiveIn.refused("it holds " + path + ", which its manifest does not name.");
                if (links.put(path, entry.linkTarget()) != null) throw ArchiveIn.refused("it holds " + path + " twice.");
            }
            case FILE -> {
                if (path.equals(ModelPack.MANIFEST)) {
                    readManifest(content);
                    return;
                }
                if (manifest != null && !manifest.files().containsKey(path)) throw ArchiveIn.refused("it holds " + path + ", which its manifest does not name.");
                if (sums.containsKey(path)) throw ArchiveIn.refused("it holds " + path + " twice.");
                Path target = staging.resolve(path);
                Files.createDirectories(target.getParent());
                MessageDigest digest = ModelImport.sha256();
                try (OutputStream out = Files.newOutputStream(target)) {
                    job.copy(content, out, digest, "", 0);
                }
                sums.put(path, ModelImport.hex(digest));
                if (entry.executable()) ModelImport.makeExecutable(target);
            }
        }
    }

    /** The manifest, read and checked as soon as it comes: a pack for another platform is refused before its gigabytes. */
    private void readManifest(InputStream content) throws IOException {
        if (manifest != null) throw ArchiveIn.refused("it holds two manifests.");
        byte[] bytes = content.readNBytes(MAX_MANIFEST + 1);
        if (bytes.length > MAX_MANIFEST) throw ArchiveIn.refused("its " + ModelPack.MANIFEST + " is larger than a manifest can be.");
        manifestText = new String(bytes, StandardCharsets.UTF_8);
        manifest = ModelPack.read(manifestText);
        manifest.checkPlatform(Platform.current().orElse(null));
        for (String path : sums.keySet()) {
            if (!manifest.files().containsKey(path)) throw ArchiveIn.refused("it holds " + path + ", which its manifest does not name.");
        }
        for (String path : links.keySet()) {
            if (!manifest.links().containsKey(path)) throw ArchiveIn.refused("it holds " + path + ", which its manifest does not name.");
        }
    }

    /** An entry's path inside {@code llm/}, checked to be a plain one; null for {@code llm/} itself. Anything outside it: refused. */
    private static String inPack(String entryPath) {
        String path = entryPath.startsWith("./") ? entryPath.substring(2) : entryPath;
        if (path.equals("llm") || path.equals(ROOT)) return null;
        if (!path.startsWith(ROOT)) throw ArchiveIn.refused("it holds " + entryPath + ", outside its llm/ folder.");
        path = path.substring(ROOT.length());
        if (path.endsWith("/")) path = path.substring(0, path.length() - 1);
        ModelPack.checkPath(path);
        return path;
    }

    /** The pack as unpacked, against its manifest: every file with its sum, no other, its links, its model a GGUF. */
    private void check() {
        job.progress("Checking the files", 0, 0);
        if (manifest == null) throw ArchiveIn.refused("it holds no llm/" + ModelPack.MANIFEST + ", the manifest of a JTests model pack.");
        for (Map.Entry<String, String> file : manifest.files().entrySet()) {
            String sum = sums.get(file.getKey());
            if (sum == null) throw ArchiveIn.refused(file.getKey() + ", which its manifest names, is missing.");
            if (!sum.equals(file.getValue())) {
                throw ArchiveIn.refused(file.getKey() + " is not the file its manifest names: its SHA-256 differs. The pack is damaged or was "
                        + "changed: download it again.");
            }
        }
        if (!links.equals(manifest.links())) throw ArchiveIn.refused("its symbolic links are not those its manifest names.");
        if (!ModelImport.isGguf(staging.resolve(manifest.model().file()))) throw ArchiveIn.refused("its model, " + manifest.model().file() + ", is not a GGUF model.");
    }

    /**
     * Moves the pack into the data folder, the integrated model's server stopped first: the llama.cpp of the pack
     * imported before goes — the files its manifest names, nothing else —, this pack's takes its place, its models join
     * those there (one of the same name replaced), and its manifest is kept, for the next pack to know what to replace.
     */
    private void install() throws IOException {
        job.progress("Installing", 0, 0);
        Path folder = models.folder();
        models.change(() -> {
            for (ModelPack before : models.installedPack().stream().toList()) {
                for (String path : before.llamaCppPaths()) Files.deleteIfExists(folder.resolve(path));
            }
            Files.deleteIfExists(folder.resolve(ModelPack.MANIFEST));
            for (String path : manifest.files().keySet()) {
                Path target = folder.resolve(path);
                Files.createDirectories(target.getParent());
                Files.move(staging.resolve(path), target, StandardCopyOption.REPLACE_EXISTING);
            }
            for (Map.Entry<String, String> link : manifest.links().entrySet()) {
                Path target = folder.resolve(link.getKey());
                if (Files.exists(target, LinkOption.NOFOLLOW_LINKS)) Files.delete(target);
                Files.createSymbolicLink(target, Path.of(link.getValue()));
            }
            // the server runs once imported, whatever mode the archive gave it
            ModelImport.makeExecutable(folder.resolve(manifest.llamaCpp().server()));
            Files.writeString(folder.resolve(ModelPack.MANIFEST), manifestText, StandardCharsets.UTF_8);
        });
    }
}
