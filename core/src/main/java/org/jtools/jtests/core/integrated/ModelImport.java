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
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;

/**
 * The import of a model into JTests' data folder, from a file of this computer named by its path: JTests runs here,
 * and a model weighs gigabytes, so the page never sends it — the program reads it from the disk. A model pack
 * ({@code .tar.gz}, {@code .zip}) is unpacked and checked against its manifest ({@link PackImport}); llama.cpp's own
 * release archive, as GitHub serves it, is checked against its release's sum and its server unpacked
 * ({@link LlamaCppRelease}); a GGUF model ({@code .gguf}) is checked to be one and copied into {@code models/}, to run
 * on the llama.cpp a pack or a release archive brought. A download from the models' authors ({@link ModelDownload})
 * is the same job, its files written in a folder of their own, checked, then installed as an import would. One
 * import at a time, on a thread of its own: the page polls its {@link State}, and may cancel it. Whatever ends it —
 * done, refused, failed, cancelled —, nothing half written is left where the integrated model is looked for: a pack is
 * unpacked into a folder of its own and moved into place once checked whole, what it replaces put back if that fails;
 * a GGUF copied into a {@code .part} file renamed once complete. Only a program killed while a pack's files move can
 * leave them half moved.
 */
public final class ModelImport {

    /** Where an import is. */
    public enum Status {
        IDLE, RUNNING, DONE, FAILED, CANCELLED;

        /** As the API says it: {@code idle}, {@code running}… */
        public String jsonName() { return name().toLowerCase(Locale.ROOT); }
    }

    /** What is imported: a model pack, llama.cpp's release archive, or a GGUF model; or a model downloaded. */
    public enum Kind {
        PACK, LLAMA_CPP, GGUF, DOWNLOAD;

        public String jsonName() { return name().toLowerCase(Locale.ROOT); }

        /** The kind of a file, by its name: llama.cpp's release archive, a pack's archive, or a GGUF model; none for any other. */
        static Kind of(String fileName) {
            if (LlamaCppRelease.isArchiveName(fileName)) return LLAMA_CPP;
            String name = fileName.toLowerCase(Locale.ROOT);
            if (name.endsWith(".tar.gz") || name.endsWith(".tgz") || name.endsWith(".zip")) return PACK;
            if (name.endsWith(IntegratedModels.GGUF)) return GGUF;
            return null;
        }
    }

    /**
     * An import as the page shows it: the file, what it does now ({@code step}), how far — {@code done} bytes of
     * {@code total} —, and once ended, what it did or why not ({@code message}) and the model it brought.
     */
    public record State(Status status, String file, Kind kind, String step, long done, long total, String message, String model) {
        static final State IDLE = new State(Status.IDLE, "", null, "", 0, 0, "", "");

        State at(String now, long bytes, long of) { return new State(status, file, kind, now, bytes, of, message, model); }

        State ended(Status end, String why, String imported) { return new State(end, file, kind, "", done, total, why, imported); }
    }

    /** How an import is told to stop between its chunks. */
    static final class Cancelled extends RuntimeException {
        Cancelled() {
            super("cancelled", null, false, false);
        }
    }

    /** A GGUF model's first four bytes. */
    private static final byte[] GGUF_MAGIC = {'G', 'G', 'U', 'F'};
    /** What is kept free on the disk beyond what an import writes. */
    private static final long SPARE = 64L << 20;
    private static final int CHUNK = 1 << 20;
    private static final Logger LOG = Logger.getLogger(ModelImport.class.getName());

    private final IntegratedModels models;
    private volatile State state = State.IDLE;
    private volatile boolean cancelAsked;
    /** Run after each chunk copied: a test holds the copy there, to cancel it half way. */
    volatile Runnable afterChunk = () -> {};
    /** The llama.cpp releases whose archives are taken: the pinned ones, or a test's, of an archive it made. */
    volatile List<LlamaCppRelease> releases = LlamaCppRelease.PINNED;
    /** The models JTests downloads, and where a release's archive is downloaded from: their authors', or a test's server. */
    volatile List<ModelDownload.Downloadable> downloadable = ModelDownload.MODELS;
    volatile java.util.function.Function<LlamaCppRelease, String> llamaCppSource = ModelDownload.fromGitHub();

    /** What llama.cpp's archive takes of the disk as it is downloaded and installed, in archives' sizes: itself, and its server's files unpacked. */
    static final int UNPACKED = 3;
    /** Where a download's files are written before they are checked and installed: nothing in it is looked for as a model. */
    static final String DOWNLOADING = ".downloading";

    ModelImport(IntegratedModels models) {
        this.models = models;
    }

    State state() { return state; }

    /**
     * Starts importing the file at that path: refused at once when it is not a file JTests imports, or what it needs
     * is not there — llama.cpp, for a GGUF model; room on the disk —; the rest is checked as it is read.
     */
    synchronized State start(String path) {
        if (state.status() == Status.RUNNING) throw new JTestsException("An import is under way: wait for it to end, or cancel it.");
        Path file = existingFile(path);
        Kind kind = Kind.of(file.getFileName().toString());
        if (kind == null) {
            throw new JTestsException(file.getFileName() + " is neither a model pack (.tar.gz, .zip), llama.cpp's release archive, nor a GGUF "
                    + "model (.gguf): JTests imports those.");
        }
        long size = sizeOf(file);
        LlamaCppRelease release = kind == Kind.LLAMA_CPP ? LlamaCppRelease.of(file.getFileName().toString(), releases) : null;
        if (kind == Kind.GGUF) checkGguf(file);
        // a pack unpacks to a little more than its archive: its model barely compresses, its libraries do; of
        // llama.cpp's archive, its server's files unpack to about twice it
        checkRoom(switch (kind) {
            case PACK -> size + size / 10;
            case LLAMA_CPP -> 2 * size;
            case GGUF, DOWNLOAD -> size;
        });
        cancelAsked = false;
        state = new State(Status.RUNNING, file.toString(), kind, "Starting", 0, size, "", "");
        Thread.ofPlatform().name("model import").daemon(true).start(() -> run(file, kind, release));
        return state;
    }

    /**
     * Starts downloading that model, by its file's name, with llama.cpp when the data folder has not its pinned build:
     * refused at once when JTests does not download it, or there is not room for it.
     */
    synchronized State startDownload(String file) {
        if (state.status() == Status.RUNNING) throw new JTestsException("An import is under way: wait for it to end, or cancel it.");
        ModelDownload.Downloadable model = downloadable.stream().filter(one -> one.file().equals(file)).findFirst().orElseThrow(() -> new JTestsException(
                "JTests downloads " + String.join(", ", downloadable.stream().map(ModelDownload.Downloadable::file).toList()) + " only."));
        LlamaCppRelease release = LlamaCppRelease.forThisPlatform(releases).orElseThrow(() -> new JTestsException("JTests runs llama.cpp on Linux and Windows only."));
        boolean withLlamaCpp = needsLlamaCpp(release);
        checkRoom(model.size() + (withLlamaCpp ? UNPACKED * release.size() : 0));
        cancelAsked = false;
        state = new State(Status.RUNNING, model.file(), Kind.DOWNLOAD, "Starting", 0, model.size(), "", "");
        Thread.ofPlatform().name("model download").daemon(true).start(() -> download(model, withLlamaCpp ? release : null));
        return state;
    }

    /** Whether a download needs llama.cpp too: the data folder has none, or another build than that one. */
    boolean needsLlamaCpp(LlamaCppRelease release) {
        boolean thatBuild = models.installedPack().map(pack -> pack.llamaCpp().build().equals(release.build())).orElse(false);
        return !thatBuild || !Files.isRegularFile(models.folder().resolve(release.server()));
    }

    /**
     * The model's licence, then llama.cpp's archive — installed as an import of it is —, then the model, each checked
     * against its SHA-256 as it comes; the model and its licence moved into {@code models/} once both are whole.
     */
    private void download(ModelDownload.Downloadable model, LlamaCppRelease release) {
        Path folder = models.folder().resolve(DOWNLOADING);
        boolean llamaCppInstalled = false;
        try {
            deleteTree(folder);   // what a download cut short by the program's end left
            Files.createDirectories(folder);
            ModelDownload fetching = new ModelDownload(this);
            Path licence = folder.resolve("LICENSE");
            fetching.fetch(model.licenceUrl(), licence, model.licenceSha256(), "Downloading " + model.name() + "'s licence", 0);
            if (release != null) {
                Path archive = folder.resolve(release.archive());
                fetching.fetch(llamaCppSource.apply(release), archive, release.sha256(), "Downloading llama.cpp " + release.build(), release.size());
                new PackImport(this, models, archive, release).run();
                llamaCppInstalled = true;
                Files.deleteIfExists(archive);
            }
            Path gguf = folder.resolve(model.file());
            fetching.fetch(model.url(), gguf, model.sha256(), "Downloading " + model.file(), model.size());
            checkCancelled();
            if (!isGguf(gguf)) throw new JTestsException(model.file() + " is not a GGUF model: its file does not begin with \"GGUF\".");
            progress("Installing", 0, 0);
            Path target = models.modelsFolder().resolve(model.file());
            models.change(() -> {
                Files.createDirectories(target.getParent());
                Files.move(licence, IntegratedModels.licenceOf(target), StandardCopyOption.REPLACE_EXISTING);
                Files.move(gguf, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            });
            state = state.ended(Status.DONE, "Downloaded " + model.name() + " (" + model.file() + ")" + (release == null ? "" : " and llama.cpp "
                    + release.build()) + ", with their licences, from their authors. Use it: it is listed under The integrated model.", model.file());
            LOG.info(() -> "model downloaded: " + model.file());
        } catch (Cancelled cancelled) {
            state = state.ended(Status.CANCELLED, llamaCppInstalled ? "Download cancelled: llama.cpp is installed, the model was not kept."
                    : "Download cancelled: nothing of it was kept.", "");
        } catch (JTestsException refused) {
            state = state.ended(Status.FAILED, refused.getMessage(), "");
        } catch (IOException | RuntimeException failed) {
            LOG.log(Level.WARNING, "model download failed", failed);
            String why = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
            state = state.ended(Status.FAILED, "The download failed: " + why + ". Is there room enough on the disk?", "");
        } finally {
            try {
                deleteTree(folder);
            } catch (IOException stuck) {
                LOG.log(Level.WARNING, "the folder " + folder + " could not be removed", stuck);
            }
        }
    }

    /** Asks the import under way to stop at its next chunk; what it wrote is removed. */
    State cancel() {
        cancelAsked = true;
        return state;
    }

    private void run(Path file, Kind kind, LlamaCppRelease release) {
        try {
            if (kind == Kind.PACK) {
                ModelPack pack = new PackImport(this, models, file).run();
                state = state.ended(Status.DONE, "Imported " + pack.model().name() + " (" + pack.modelName() + ") and llama.cpp "
                        + pack.llamaCpp().build() + ", with their licences.", pack.modelName());
            } else if (kind == Kind.LLAMA_CPP) {
                ModelPack installed = new PackImport(this, models, file, release).run();
                state = state.ended(Status.DONE, "Installed llama.cpp " + installed.llamaCpp().build() + ", with its licences. Now import a "
                        + "GGUF model to run on it.", "");
            } else {
                String name = copyGguf(file);
                state = state.ended(Status.DONE, "Imported " + name + ". Use only a model whose licence allows your use: JTests does not check it.", name);
            }
            LOG.info(() -> "model imported: " + state.model());
        } catch (Cancelled cancelled) {
            state = state.ended(Status.CANCELLED, "Import cancelled: nothing of it was kept.", "");
        } catch (JTestsException refused) {
            state = state.ended(Status.FAILED, refused.getMessage(), "");
        } catch (IOException | RuntimeException failed) {
            LOG.log(Level.WARNING, "model import failed", failed);
            String why = failed.getMessage() == null ? failed.getClass().getSimpleName() : failed.getMessage();
            state = state.ended(Status.FAILED, "The import failed: " + why + ". Is there room enough on the disk?", "");
        }
    }

    /** Copies a GGUF model into {@code models/}, as a {@code .part} file renamed once complete. Its name, there. */
    private String copyGguf(Path file) throws IOException {
        String name = modelName(file.getFileName().toString());
        Path folder = models.modelsFolder();
        Files.createDirectories(folder);
        Path part = folder.resolve("." + name + ".part");
        try {
            try (InputStream in = Files.newInputStream(file); OutputStream out = Files.newOutputStream(part)) {
                copy(in, out, null, "Copying " + file.getFileName(), state.total());
            }
            Path target = folder.resolve(name);
            models.change(() -> {
                Files.move(part, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                // a pack's model of the same name replaced: its licence is not this file's
                Files.deleteIfExists(IntegratedModels.licenceOf(target));
            });
            return name;
        } finally {
            Files.deleteIfExists(part);
        }
    }

    /**
     * Copies a stream to another, in chunks, each one looked at for a cancel, its SHA-256 computed on the way when a
     * digest is given; tells the progress when {@code total} is the copy's own (a GGUF's), not the archive's.
     */
    long copy(InputStream in, OutputStream out, MessageDigest digest, String step, long total) throws IOException {
        byte[] buffer = new byte[CHUNK];
        long copied = 0;
        int read;
        while ((read = in.read(buffer)) >= 0) {
            checkCancelled();
            out.write(buffer, 0, read);
            if (digest != null) digest.update(buffer, 0, read);
            copied += read;
            if (total > 0) progress(step, copied, total);
            afterChunk.run();
        }
        return copied;
    }

    void checkCancelled() {
        if (cancelAsked) throw new Cancelled();
    }

    void progress(String step, long done, long total) {
        State now = state;
        if (now.status() == Status.RUNNING) state = now.at(step, done, total);
    }

    /** A file's SHA-256 digest. */
    static MessageDigest sha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException none) {
            throw new IllegalStateException("every JDK has SHA-256", none);
        }
    }

    static String hex(MessageDigest digest) { return HexFormat.of().formatHex(digest.digest()); }

    /** Whether a file begins as a GGUF model does: "GGUF". */
    static boolean isGguf(Path file) {
        try (InputStream in = Files.newInputStream(file)) {
            return java.util.Arrays.equals(in.readNBytes(GGUF_MAGIC.length), GGUF_MAGIC);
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

    /** Removes a folder and all it holds; nothing when it is not there. */
    static void deleteTree(Path folder) throws IOException {
        if (!Files.exists(folder, java.nio.file.LinkOption.NOFOLLOW_LINKS)) return;
        try (Stream<Path> all = Files.walk(folder)) {
            for (Path path : all.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
        }
    }

    /** A GGUF model of the user's: llama.cpp to run it, and the file one — "GGUF" first —, not one imported already. */
    private void checkGguf(Path file) {
        if (models.server().isEmpty()) {
            String archive = LlamaCppRelease.forThisPlatform().map(LlamaCppRelease::archive).orElse("llama.cpp's release archive");
            throw new JTestsException("A GGUF model runs on llama.cpp: import " + archive + " first, then this model.");
        }
        if (!isGguf(file)) throw new JTestsException(file.getFileName() + " is not a GGUF model: its file does not begin with \"GGUF\".");
        try {
            Path folder = models.modelsFolder();
            if (Files.isDirectory(folder) && file.toRealPath().startsWith(folder.toRealPath())) {
                throw new JTestsException(file.getFileName() + " is imported already.");
            }
        } catch (IOException unreadable) {
            throw new JTestsException(file + " cannot be read: " + unreadable.getMessage());
        }
    }

    /** Room on the data folder's disk for what the import writes, about. */
    private void checkRoom(long size) {
        try {
            Files.createDirectories(models.folder());
            long free = Files.getFileStore(models.folder()).getUsableSpace();
            if (free < size + SPARE) {
                throw new JTestsException("There is not room enough on the disk of " + models.folder() + ": the import needs "
                        + gigabytes(size + SPARE) + ", " + gigabytes(free) + " are free.");
            }
        } catch (IOException unknown) {
            throw new JTestsException(models.folder() + " cannot be written: " + unknown.getMessage());
        }
    }

    /** The file a path names on this computer: there, a file, readable. */
    private static Path existingFile(String path) {
        String given = path == null ? "" : path.strip();
        if (given.length() >= 2 && given.startsWith("\"") && given.endsWith("\"")) given = given.substring(1, given.length() - 1);
        if (given.isEmpty()) throw new JTestsException("Give the path of the file to import: a model pack or a GGUF model.");
        Path file;
        try {
            file = Path.of(given.startsWith("~/") || given.startsWith("~\\") ? System.getProperty("user.home") + given.substring(1) : given);
        } catch (InvalidPathException notAPath) {
            throw new JTestsException(given + " is not a path on this computer.");
        }
        if (!file.isAbsolute()) throw new JTestsException("Give the file's whole path, from the root: " + given + " is not one.");
        if (!Files.exists(file)) throw new JTestsException("There is no file " + file + " on this computer.");
        if (!Files.isRegularFile(file)) throw new JTestsException(file + " is not a file.");
        if (!Files.isReadable(file)) throw new JTestsException(file + " cannot be read: JTests may not open it.");
        return file;
    }

    private static long sizeOf(Path file) {
        try {
            return Files.size(file);
        } catch (IOException unreadable) {
            throw new JTestsException(file + " cannot be read: " + unreadable.getMessage());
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
