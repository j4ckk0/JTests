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

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.Sha256;

/**
 * Model packs for the tests, a few bytes each, made as the build makes the real ones: a folder gathering a fake
 * llama.cpp — a server, a library and the two links that name it — and the licences; its manifest, written by
 * {@link ModelPackBuild}; then the archive, {@code llm/} and all it holds, the model beside — as a tar.gz with a tar's
 * modes and links, or a zip. The tests change its entries to make the packs an import must refuse.
 */
public final class TestPacks {

    /** A GGUF model of a few bytes: its magic, then anything. */
    static final byte[] MODEL = "GGUF\3\0\0\0a tiny model's weights".getBytes(StandardCharsets.ISO_8859_1);
    static final String MODEL_FILE = "Tiny-Q8_0.gguf";
    /** An entry that is a folder, in the archives' entries. */
    public static final Object FOLDER = new Object();

    /** An entry that is a symbolic link to that file beside it. */
    record Link(String target) {}

    private TestPacks() {}

    /** This JTests' platform, as a pack's manifest says it. */
    public static String here() { return Platform.current().orElseThrow().id(); }

    /** Another platform than this JTests'. */
    static String elsewhere() { return here().equals("linux") ? "windows" : "linux"; }

    /** A pack's folder for that platform as the build gathers it — its llm/, the model aside —, with links unless {@code links} is false. */
    static Path stage(Path folder, String platform, boolean links) throws IOException {
        Files.createDirectories(folder.resolve("models"));
        Path server = folder.resolve(platform.equals("windows") ? "llama-server.exe" : "llama-server");
        Files.writeString(server, "#!/bin/sh\necho llama-server\n");
        ModelFiles.makeExecutable(server);
        Files.writeString(folder.resolve("libllama.so.0.4.0"), "a library");
        if (links) {
            Files.createSymbolicLink(folder.resolve("libllama.so.0"), Path.of("libllama.so.0.4.0"));
            Files.createSymbolicLink(folder.resolve("libllama.so"), Path.of("libllama.so.0"));
        }
        Files.writeString(folder.resolve("LICENSE"), "MIT License, llama.cpp");
        Files.writeString(folder.resolve("models/Tiny-Q8_0-LICENSE"), "Apache License 2.0, Tiny");
        return folder;
    }

    /** The manifest the build writes for that folder, for that platform. */
    static ModelPack manifest(Path stage, String platform) throws IOException {
        return ModelPackBuild.manifest(stage, "1.2.1", platform, "Tiny", MODEL_FILE, sha256(MODEL), "b10896",
                "https://models.example/tiny", "https://llama.example/b10896");
    }

    /**
     * The archive's entries for a pack gathered in that folder: llm/, its files and links, the model, then the
     * manifest — last, so that the import is shown not to need it first.
     */
    static Map<String, Object> entries(Path stage, String manifest) throws IOException {
        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put("llm/", FOLDER);
        try (Stream<Path> all = Files.walk(stage)) {
            for (Path path : all.sorted().toList()) {
                String relative = stage.relativize(path).toString().replace('\\', '/');
                if (relative.isEmpty() || relative.equals(ModelPack.MANIFEST)) continue;
                if (Files.isSymbolicLink(path)) entries.put("llm/" + relative, new Link(Files.readSymbolicLink(path).toString()));
                else if (Files.isDirectory(path)) entries.put("llm/" + relative + "/", FOLDER);
                else entries.put("llm/" + relative, Files.readAllBytes(path));
            }
        }
        entries.put("llm/models/" + MODEL_FILE, MODEL);
        entries.put("llm/" + ModelPack.MANIFEST, manifest.getBytes(StandardCharsets.UTF_8));
        return entries;
    }

    /** A pack for this platform, as a tar.gz: its folder made in {@code work}, the archive at {@code archive}. */
    static Path pack(Path work, Path archive) throws IOException {
        Path stage = stage(work, here(), true);
        return tarGz(entries(stage, manifest(stage, here()).json()), archive);
    }

    /** A tar.gz of those entries, in their order: ustar headers, a pax header for the paths {@code pax} names. */
    static Path tarGz(Map<String, Object> entries, Path archive) throws IOException {
        try (OutputStream out = new GZIPOutputStream(Files.newOutputStream(archive))) {
            tar(entries, out);
        }
        return archive;
    }

    /** A tar of those entries into {@code out}, as {@link #tarGz} writes it: an FFmpeg build's test writes it into an xz. */
    public static void tar(Map<String, Object> entries, OutputStream out) throws IOException {
        for (Map.Entry<String, Object> entry : entries.entrySet()) {
            String path = entry.getKey();
            Object value = entry.getValue();
            if (value == FOLDER) {
                header(out, path, 0, '5', "", 0755);
            } else if (value instanceof Link link) {
                header(out, path, 0, '2', link.target(), 0777);
            } else {
                byte[] bytes = (byte[]) value;
                boolean executable = path.endsWith("llama-server") || path.contains(".so");
                if (path.length() > 90) {
                    // a long name, as the build's tar writes it: a pax header first, holding the path
                    byte[] record = paxRecord("path", path);
                    header(out, "PaxHeaders/x", record.length, 'x', "", 0644);
                    out.write(record);
                    out.write(new byte[(512 - record.length % 512) % 512]);
                    path = "cut";
                }
                header(out, path, bytes.length, '0', "", executable ? 0755 : 0644);
                out.write(bytes);
                out.write(new byte[(512 - bytes.length % 512) % 512]);
            }
        }
        out.write(new byte[1024]);
    }

    /** A zip of those entries; a link has no place in a zip, and is left out. */
    public static Path zip(Map<String, Object> entries, Path archive) throws IOException {
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (Map.Entry<String, Object> entry : entries.entrySet()) {
                if (entry.getValue() instanceof Link) continue;
                out.putNextEntry(new ZipEntry(entry.getKey()));
                if (entry.getValue() instanceof byte[] bytes) out.write(bytes);
                out.closeEntry();
            }
        }
        return archive;
    }

    /** Waits for the import to end, as the page polls it. */
    static ModelInstall.State ended(IntegratedModels models) throws InterruptedException {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (models.importState().status() == ModelInstall.Status.RUNNING) {
            if (System.nanoTime() > deadline) throw new AssertionError("the import did not end: " + models.importState());
            Thread.sleep(20);
        }
        return models.importState();
    }

    public static String sha256(byte[] bytes) {
        java.security.MessageDigest digest = Sha256.digest();
        digest.update(bytes);
        return Sha256.hex(digest);
    }

    private static byte[] paxRecord(String key, String value) {
        String body = " " + key + "=" + value + "\n";
        int length = body.getBytes(StandardCharsets.UTF_8).length;
        int total = length + String.valueOf(length).length();
        if (String.valueOf(total).length() != String.valueOf(length).length()) total++;
        return (total + body).getBytes(StandardCharsets.UTF_8);
    }

    private static void header(OutputStream out, String name, long size, char type, String link, int mode) throws IOException {
        byte[] header = new byte[512];
        put(header, 0, name);
        octal(header, 100, 8, mode);
        octal(header, 108, 8, 0);
        octal(header, 116, 8, 0);
        octal(header, 124, 12, size);
        octal(header, 136, 12, 0);
        Arrays.fill(header, 148, 156, (byte) ' ');
        header[156] = (byte) type;
        put(header, 157, link);
        put(header, 257, "ustar");
        put(header, 263, "00");
        long sum = 0;
        for (byte b : header) sum += b & 0xff;
        put(header, 148, String.format("%06o", sum));
        header[154] = 0;
        header[155] = ' ';
        out.write(header);
    }

    private static void put(byte[] header, int offset, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        System.arraycopy(bytes, 0, header, offset, bytes.length);
    }

    private static void octal(byte[] header, int offset, int length, long value) {
        put(header, offset, String.format("%0" + (length - 1) + "o", value));
    }
}
