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
import java.net.URISyntaxException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.jtools.jtests.core.port.IntegratedModel;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Platform;

/**
 * The integrated models: the language models this JTests runs itself, with llama.cpp's server, nothing leaving the
 * computer. They are found in two places. JTests' data folder, {@code llm/} beside the workspace
 * ({@code ~/.jtests/llm}), is where the user imports them ({@link ModelInstall}): llama.cpp's release archive
 * unpacks there its server, with its licences; a GGUF file goes into its {@code models/}, and runs on it. A model pack
 * unpacks both there. The folder {@code llm/} beside the jar, and the one {@value #FOLDER_PROPERTY} names, are read
 * too: a with-model distribution's {@code model.gguf}, or a pack unpacked there by hand.
 *
 * <pre>
 * ~/.jtests/llm/
 *   jtests-model-pack.json        the manifest of the pack whose llama.cpp is here
 *   llama-server, lib*.so*, LICENSE…   llama.cpp's server, its libraries, its licence
 *   models/
 *     Qwen3-1.7B-Q8_0.gguf        a model, by its file's name
 *     Qwen3-1.7B-Q8_0-LICENSE     its licence, when a pack brought it
 * </pre>
 */
public final class IntegratedModels implements AutoCloseable {

    /** A folder read as {@code llm/} beside the program's jar is, and before it: a with-model distribution's, for a trial or a test. */
    public static final String FOLDER_PROPERTY = "jtests.llm";
    static final String MODELS = "models";
    static final String GGUF = ".gguf";
    /** A model's licence, beside it: {@code Qwen3-1.7B-Q8_0-LICENSE} for {@code Qwen3-1.7B-Q8_0.gguf}. */
    static final String LICENCE = "-LICENSE";
    /** What a with-model distribution of JTests 1.2 carries in its {@code llm/}: the model, and its licence. */
    static final String CARRIED_MODEL = "model.gguf", CARRIED_LICENCE = "model-LICENSE";

    private final Path folder;
    private final List<Path> programFolders;
    private final ModelInstall importer;
    /** What stops the integrated model's server before its files are replaced or removed: the program's models give it. */
    private volatile Runnable beforeChange = () -> {};
    /** A removal, and an import's last moves, one at a time. */
    private final Object changes = new Object();

    /**
     * @param folder         JTests' data folder for the models, {@code ~/.jtests/llm}: what imports write, removals remove
     * @param programFolders the folders a with-model distribution carries its model in: read, never written
     */
    public IntegratedModels(Path folder, List<Path> programFolders) {
        this.folder = folder.toAbsolutePath();
        this.programFolders = List.copyOf(programFolders);
        this.importer = new ModelInstall(this);
    }

    /** The folders a with-model distribution carries its model in: the system property's, then {@code llm/} beside the program's jar. */
    public static List<Path> programFolders() {
        List<Path> folders = new ArrayList<>();
        String named = System.getProperty(FOLDER_PROPERTY);
        if (named != null && !named.isBlank()) folders.add(Path.of(named).toAbsolutePath());
        try {
            Path jar = Path.of(IntegratedModels.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            if (jar.getParent() != null) folders.add(jar.getParent().resolve("llm"));
        } catch (URISyntaxException | RuntimeException unknown) {
            // a class loaded from nowhere a path names: only the system property names the folder
        }
        return folders;
    }

    /** JTests' data folder for the models, {@code ~/.jtests/llm}. */
    public Path folder() { return folder; }

    Path modelsFolder() { return folder.resolve(MODELS); }

    /** llama.cpp's server, as this platform names it. */
    static String serverName() { return LlamaCppRelease.serverFile(Platform.current().map(Platform::id).orElse("")); }

    /** llama.cpp's server: the data folder's — a pack's or a release archive's —, else a with-model distribution's. */
    public Optional<Path> server() {
        return Stream.concat(Stream.of(folder), programFolders.stream()).map(candidate -> candidate.resolve(serverName()))
                .filter(server -> Files.isRegularFile(server) && Files.isExecutable(server)).findFirst();
    }

    /** The archive of llama.cpp's release that this platform's JTests installs: {@code llama-b10896-bin-ubuntu-x64.tar.gz}; empty on another. */
    public String llamaCppArchive() { return LlamaCppRelease.forThisPlatform().map(LlamaCppRelease::archive).orElse(""); }

    /** The page of that release, where its archive is downloaded; empty on a platform JTests has no llama.cpp for. */
    public String llamaCppPage() { return LlamaCppRelease.forThisPlatform().map(LlamaCppRelease::page).orElse(""); }

    /** The pack whose llama.cpp is in the data folder, as its manifest says; none before a pack is imported. */
    public Optional<ModelPack> installedPack() {
        Path manifest = folder.resolve(ModelPack.MANIFEST);
        if (!Files.isRegularFile(manifest)) return Optional.empty();
        try {
            return Optional.of(ModelPack.read(Files.readString(manifest, StandardCharsets.UTF_8)));
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /**
     * The models this JTests can run, by name: those beside the program's jar first — the one a choice of
     * "the integrated model" with no name runs —, then those imported, by their names. A name is
     * listed once: an imported model hides a distribution's of the same name.
     */
    public List<IntegratedModel> models() {
        List<IntegratedModel> imported = ggufFiles(modelsFolder(), false);
        Set<String> names = new HashSet<>();
        imported.forEach(model -> names.add(model.name()));
        List<IntegratedModel> all = new ArrayList<>();
        for (Path program : programFolders) {
            Path carried = program.resolve(CARRIED_MODEL);
            if (Files.isRegularFile(carried) && names.add(CARRIED_MODEL)) {
                Path licence = program.resolve(CARRIED_LICENCE);
                all.add(new IntegratedModel(CARRIED_MODEL, carried, size(carried), Files.isRegularFile(licence) ? licence : null, true));
            }
            for (IntegratedModel model : ggufFiles(program.resolve(MODELS), true)) if (names.add(model.name())) all.add(model);
        }
        all.addAll(imported);
        return all;
    }

    /** Whether the integrated model can run: llama.cpp's server, and a model. */
    public boolean runnable() { return server().isPresent() && !models().isEmpty(); }

    /** The model of that name; for an empty name, the first one — a with-model distribution's, when it carries one. */
    public IntegratedModel resolve(String name) {
        List<IntegratedModel> all = models();
        if (all.isEmpty()) {
            throw new JTestsException("There is no integrated model: import " + (server().isEmpty() ? "llama.cpp, then a GGUF model" : "a GGUF model")
                    + " (File ▸ Import a model…).");
        }
        if (name == null || name.isEmpty()) return all.getFirst();
        return all.stream().filter(model -> model.name().equals(name)).findFirst().orElseThrow(() -> new JTestsException(
                "The integrated model " + name + " is not there any more: choose another in Language model."));
    }

    /** Removes an imported model, and its licence; a distribution's own is not JTests' to remove. Its server is stopped first. */
    public void remove(String name) {
        if (importer.state().status() == ModelInstall.Status.RUNNING) throw new JTestsException("An import is under way: wait for it to end, or cancel it.");
        IntegratedModel model = models().stream().filter(one -> one.name().equals(name)).findFirst()
                .orElseThrow(() -> new JTestsException("No integrated model is named " + name + "."));
        if (model.carried()) throw new JTestsException(model.name() + " comes with this JTests: it cannot be removed.");
        try {
            change(() -> {
                Files.deleteIfExists(model.file());
                Files.deleteIfExists(licenceOf(model.file()));
            });
        } catch (IOException failed) {
            throw new JTestsException(model.name() + " could not be removed: " + failed.getMessage());
        }
    }

    /** Sets what stops the integrated model's server, before its files are replaced or removed. */
    public void whenChanging(Runnable stopServer) { beforeChange = stopServer; }

    /**
     * Starts importing that file of this computer, a model pack, llama.cpp's release archive or a GGUF model, on a
     * thread of its own: {@link ModelInstall}.
     */
    public ModelInstall.State startImport(String path) { return importer.start(path); }

    /**
     * Starts downloading that model from its authors, by its file's name, with llama.cpp when it is not here yet, on a
     * thread of its own: {@link ModelDownload}. It is followed and cancelled as an import is.
     */
    public ModelInstall.State startDownload(String file) { return importer.startDownload(file); }

    /**
     * A model JTests downloads, as the page offers it: its name, file, size, licence and repository, and what its
     * download takes of the disk — with llama.cpp's archive and its server unpacked, when it comes too.
     */
    public record Offered(String name, String file, long size, String licence, String source, long needs) {}

    /** The models JTests downloads. */
    public List<Offered> downloadable() {
        long llamaCpp = llamaCppToDownload();
        return importer.downloadable.stream().map(model -> new Offered(model.name(), model.file(), model.size(), model.licence(), model.repository(),
                model.size() + ModelInstall.UNPACKED * llamaCpp)).toList();
    }

    /** The size of llama.cpp's archive a download would fetch too; 0 when this data folder has its build already, or the platform none. */
    public long llamaCppToDownload() {
        return LlamaCppRelease.forThisPlatform(importer.releases).filter(importer::needsLlamaCpp).map(LlamaCppRelease::size).orElse(0L);
    }

    /** The import under way, or the last one: what it does, how far it is, or how it ended. */
    public ModelInstall.State importState() { return importer.state(); }

    /** Cancels the import under way: nothing it wrote is kept, but a llama.cpp a download installed already. */
    public ModelInstall.State cancelImport() { return importer.cancel(); }

    /** The folders and importable files of a folder of this computer, for the import's chooser. */
    public ImportableFiles.Listing browse(String folder) { return ImportableFiles.list(folder); }

    /** The import, for the tests to hold it half way. */
    ModelInstall importer() { return importer; }

    /** The program's end: an import under way is cancelled. */
    @Override
    public void close() { importer.cancel(); }

    /** A change of the data folder's files, the integrated model's server stopped first: one change at a time. */
    void change(FileChange change) throws IOException {
        synchronized (changes) {
            beforeChange.run();
            change.run();
        }
    }

    @FunctionalInterface
    interface FileChange {
        void run() throws IOException;
    }

    /** The licence beside a model: {@code X-LICENSE} for {@code X.gguf}. */
    static Path licenceOf(Path model) {
        String name = model.getFileName().toString();
        return model.resolveSibling(name.substring(0, name.length() - GGUF.length()) + LICENCE);
    }

    /** The GGUF files of a folder, by name; none when it is not there. A file being copied ({@code .part}) or hidden is not one. */
    private static List<IntegratedModel> ggufFiles(Path folder, boolean carried) {
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> {
                String name = file.getFileName().toString();
                return name.endsWith(GGUF) && !name.startsWith(".") && Files.isRegularFile(file);
            }).sorted(Comparator.comparing(file -> file.getFileName().toString().toLowerCase(Locale.ROOT))).map(file -> {
                Path licence = licenceOf(file);
                return new IntegratedModel(file.getFileName().toString(), file, size(file), Files.isRegularFile(licence) ? licence : null, carried);
            }).toList();
        } catch (IOException unreadable) {
            return List.of();
        }
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException gone) {
            return 0;
        }
    }
}
