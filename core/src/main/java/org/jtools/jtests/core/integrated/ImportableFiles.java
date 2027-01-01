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

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;

/**
 * The folders and files of this computer, for the import's chooser: a page cannot give a file's path — a browser hides
 * it —, and a model weighs gigabytes, never sent through HTTP; JTests runs here, so it lists the folder the user
 * opens, and the import reads the file chosen from the disk. A folder shows its folders and the files JTests imports —
 * model packs and llama.cpp's release archive ({@code .tar.gz}, {@code .zip}), and GGUF models —, not hidden ones, nor
 * anything else: names and sizes, never a content.
 */
public final class ImportableFiles {

    /** A folder as the chooser shows it: where it is, the one above (empty at a root), this computer's roots, what it holds. */
    public record Listing(String folder, String parent, List<String> roots, List<Folder> folders, List<Item> files) {}

    /** A folder in it: its name, and its whole path, to open it. */
    public record Folder(String name, String path) {}

    /** A file JTests can import: its name, whole path, size and kind. */
    public record Item(String name, String path, long size, ModelInstall.Kind kind) {}

    /** The downloads folder's line in the desktop's {@code user-dirs.dirs}: {@code XDG_DOWNLOAD_DIR="$HOME/Downloads"}. */
    private static final Pattern XDG_DOWNLOAD = Pattern.compile("XDG_DOWNLOAD_DIR=\"([^\"]+)\"");
    /** The most a folder shows of each: enough for a downloads folder. */
    static final int MAX = 500;

    private ImportableFiles() {}

    /** A folder of this computer, as {@link #folder} finds it from what is named. */
    static Listing list(String named) {
        Path folder = folder(named);
        List<Folder> folders = new ArrayList<>();
        List<Item> files = new ArrayList<>();
        try (Stream<Path> entries = Files.list(folder)) {
            for (Path entry : entries.sorted(Comparator.comparing(path -> path.getFileName().toString().toLowerCase(Locale.ROOT))).toList()) {
                String name = entry.getFileName().toString();
                if (name.startsWith(".")) continue;
                if (Files.isDirectory(entry)) {
                    if (folders.size() < MAX) folders.add(new Folder(name, entry.toString()));
                } else if (files.size() < MAX && Files.isRegularFile(entry)) {
                    ModelInstall.Kind kind = ModelInstall.Kind.of(name);
                    if (kind != null) files.add(new Item(name, entry.toString(), size(entry), kind));
                }
            }
        } catch (IOException | SecurityException unreadable) {
            throw new JTestsException(Said.of("models.unreadable", folder.toString(), Said.asIs(String.valueOf(unreadable.getMessage()))));
        }
        Path parent = folder.getParent();
        List<String> roots = Arrays.stream(File.listRoots()).map(File::getPath).toList();
        return new Listing(folder.toString(), parent == null ? "" : parent.toString(), roots, folders, files);
    }

    /**
     * The folder to show: none named, the user's downloads; a file named, the folder it is in; a path that does not
     * exist, the nearest folder above it that does — a path typed in part opens where it can.
     */
    private static Path folder(String named) {
        if (named == null || named.isBlank()) return downloads(Path.of(System.getProperty("user.home")));
        Path folder;
        try {
            folder = Path.of(named.strip()).toAbsolutePath().normalize();
        } catch (InvalidPathException notAPath) {
            throw new JTestsException(Said.of("models.notAFolder", named.strip()));
        }
        while (folder != null && !Files.isDirectory(folder)) folder = folder.getParent();
        if (folder == null) throw new JTestsException(Said.of("models.notAFolder", named.strip()));
        return folder;
    }

    /**
     * The user's downloads folder: the one the desktop names on Linux ({@code XDG_DOWNLOAD_DIR} in
     * {@code ~/.config/user-dirs.dirs}, "Téléchargements" on a French one), else {@code Downloads}, else the home folder.
     */
    static Path downloads(Path home) {
        Path named = home.resolve(".config/user-dirs.dirs");
        if (Files.isRegularFile(named)) {
            try {
                for (String line : Files.readAllLines(named)) {
                    Matcher download = XDG_DOWNLOAD.matcher(line.strip());
                    if (!download.matches()) continue;
                    String path = download.group(1);
                    Path folder = path.startsWith("$HOME") ? home.resolve(path.substring("$HOME".length()).replaceFirst("^/+", "")) : Path.of(path);
                    if (Files.isDirectory(folder)) return folder;
                }
            } catch (IOException | InvalidPathException unreadable) {
                // the desktop's names unread: the usual folder then
            }
        }
        Path downloads = home.resolve("Downloads");
        return Files.isDirectory(downloads) ? downloads : home;
    }

    private static long size(Path file) {
        try {
            return Files.size(file);
        } catch (IOException unreadable) {
            return 0;
        }
    }
}
