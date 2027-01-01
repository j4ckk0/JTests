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

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipException;
import java.util.zip.ZipFile;


/**
 * A model pack's archive read entry by entry, as it streams — a pack weighs gigabytes, never held in memory: a tar.gz
 * (Linux), its files, folders and symbolic links — llama.cpp's Linux libraries are a file and the links that name it
 * by its soname —, with the long names and sizes of POSIX (pax) and GNU headers; or a zip (Windows). Anything else a
 * tar may hold, a hard link or a device, is refused: a pack holds none. The JDK reads no tar, hence this reader, which
 * knows only what a pack needs — and the FFmpeg build JTests downloads, its tar read from its xz ({@code core.movie}).
 */
public final class ArchiveIn {

    /** What an entry is. */
    public enum Type { FILE, FOLDER, LINK }

    /** An entry: its path as the archive names it, its size, whether a tar's mode makes it executable, and a link's target. */
    public record Entry(String path, Type type, long size, boolean executable, String linkTarget) {}

    /** What is done with each entry; a file's content is read from the stream given, which ends with the file. */
    @FunctionalInterface
    public interface Reader {
        void entry(Entry entry, InputStream content) throws IOException;
    }

    /** How far the reading is: bytes read, of how many — the tar.gz's own bytes, or the zip's files' together. */
    @FunctionalInterface
    public interface Progress {
        void at(long done, long total);
    }

    private static final int BLOCK = 512;
    /** The largest header of names (pax, GNU) read: far more than any path. */
    private static final int MAX_HEADER = 1 << 20;

    private ArchiveIn() {}

    /** Reads every entry of a tar.gz, in its order. */
    static void readTarGz(Path archive, Reader reader, Progress progress) throws IOException {
        long total = Files.size(archive);
        try (InputStream file = new Counting(new BufferedInputStream(Files.newInputStream(archive), 1 << 16), total, progress);
             InputStream tar = new BufferedInputStream(new GZIPInputStream(file, 1 << 16), 1 << 16)) {
            readTar(tar, reader);
        } catch (ZipException | EOFException notGzip) {
            // GZIPInputStream says "Not in GZIP format", or the file ends before its end
            throw ModelPack.refused("it is not a tar.gz archive, or it is cut short (" + notGzip.getMessage() + ").");
        }
    }

    /**
     * Reads every entry of a zip: {@code first} before the others when the zip has it — the manifest, for its checks
     * to come before the gigabytes —, then the others in their order.
     */
    public static void readZip(Path archive, String first, Reader reader, Progress progress) throws IOException {
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            List<? extends ZipEntry> entries = Collections.list(zip.entries());
            long total = entries.stream().mapToLong(entry -> Math.max(0, entry.getSize())).sum();
            long[] done = {0};
            ZipEntry head = zip.getEntry(first);
            if (head != null) readZipEntry(zip, head, reader, done, total, progress);
            for (ZipEntry entry : entries) {
                if (head != null && entry.getName().equals(head.getName())) continue;
                readZipEntry(zip, entry, reader, done, total, progress);
            }
        } catch (ZipException notZip) {
            throw ModelPack.refused("it is not a zip archive, or it is damaged (" + notZip.getMessage() + ").");
        }
    }

    private static void readZipEntry(ZipFile zip, ZipEntry entry, Reader reader, long[] done, long total, Progress progress) throws IOException {
        if (entry.isDirectory()) {
            reader.entry(new Entry(entry.getName(), Type.FOLDER, 0, false, ""), InputStream.nullInputStream());
            return;
        }
        try (Counting content = new Counting(zip.getInputStream(entry), total, (read, all) -> progress.at(done[0] + read, all))) {
            reader.entry(new Entry(entry.getName(), Type.FILE, entry.getSize(), false, ""), content);
            content.transferTo(OutputStream.nullOutputStream());
            done[0] += content.count;
        }
    }

    /** The entries of a tar, header after header, to its two blocks of zeros. */
    public static void readTar(InputStream in, Reader reader) throws IOException {
        byte[] header = new byte[BLOCK];
        // what a pax or GNU header said of the entry that follows it
        String nextPath = null, nextLink = null;
        long nextSize = -1;
        while (true) {
            if (!readBlock(in, header)) return;   // an archive cut after its last entry, as some writers leave it
            if (allZeros(header)) return;
            checkSum(header);
            char type = (char) header[156];
            long size = nextSize >= 0 ? nextSize : number(header, 124, 12);
            String path = nextPath != null ? nextPath : name(header);
            String link = nextLink != null ? nextLink : text(header, 157, 100);
            nextPath = nextLink = null;
            nextSize = -1;
            switch (type) {
                case 'x' -> {
                    Map<String, String> pax = pax(content(in, size));
                    nextPath = pax.get("path");
                    nextLink = pax.get("linkpath");
                    if (pax.containsKey("size")) nextSize = parseSize(pax.get("size"));
                }
                case 'g' -> skip(in, padded(size));
                case 'L' -> nextPath = cString(content(in, size));
                case 'K' -> nextLink = cString(content(in, size));
                case '0', '\0', '7' -> {
                    boolean executable = (number(header, 100, 8) & 0111) != 0;
                    try (InputStream content = new Bounded(in, size)) {
                        reader.entry(new Entry(path, Type.FILE, size, executable, ""), content);
                        content.transferTo(OutputStream.nullOutputStream());
                    }
                    skip(in, padded(size) - size);
                }
                case '5' -> {
                    skip(in, padded(size));
                    reader.entry(new Entry(path, Type.FOLDER, 0, false, ""), InputStream.nullInputStream());
                }
                case '2' -> {
                    skip(in, padded(size));
                    reader.entry(new Entry(path, Type.LINK, 0, false, link), InputStream.nullInputStream());
                }
                default -> throw ModelPack.refused("it holds " + path + ", which is neither a file, a folder nor a symbolic link (tar type '" + type + "').");
            }
        }
    }

    private static boolean readBlock(InputStream in, byte[] block) throws IOException {
        int read = in.readNBytes(block, 0, BLOCK);
        if (read == 0) return false;
        if (read < BLOCK) throw ModelPack.refused("it ends in the middle of a header.");
        return true;
    }

    private static boolean allZeros(byte[] block) {
        for (byte b : block) if (b != 0) return false;
        return true;
    }

    /** A header's checksum: the sum of its bytes, its own field counted as spaces. A wrong one: not a tar, or damaged. */
    private static void checkSum(byte[] header) {
        long sum = 0;
        for (int i = 0; i < BLOCK; i++) sum += i >= 148 && i < 156 ? ' ' : header[i] & 0xff;
        if (sum != number(header, 148, 8)) throw ModelPack.refused("it is not a tar archive, or it is damaged (a header's checksum is wrong).");
    }

    /** The entry's name, its ustar prefix before it. */
    private static String name(byte[] header) {
        String name = text(header, 0, 100);
        boolean ustar = text(header, 257, 5).equals("ustar");
        String prefix = ustar ? text(header, 345, 155) : "";
        return prefix.isEmpty() ? name : prefix + "/" + name;
    }

    /** A number of a header: octal digits, or GNU's base-256 for a size past 8 GB. */
    static long number(byte[] header, int offset, int length) {
        if ((header[offset] & 0x80) != 0) {
            long value = header[offset] & 0x7f;
            for (int i = offset + 1; i < offset + length; i++) value = (value << 8) | (header[i] & 0xff);
            return value;
        }
        long value = 0;
        for (int i = offset; i < offset + length; i++) {
            byte b = header[i];
            if (b == 0 || b == ' ') {
                if (value > 0) break;
                continue;
            }
            if (b < '0' || b > '7') throw ModelPack.refused("it is not a tar archive, or it is damaged (a header's number is not one).");
            value = value * 8 + (b - '0');
        }
        return value;
    }

    private static String text(byte[] header, int offset, int length) {
        int end = offset;
        while (end < offset + length && header[end] != 0) end++;
        return new String(header, offset, end - offset, StandardCharsets.UTF_8);
    }

    private static String cString(byte[] bytes) {
        int end = 0;
        while (end < bytes.length && bytes[end] != 0) end++;
        return new String(bytes, 0, end, StandardCharsets.UTF_8);
    }

    /** A header's content: the names of a pax or GNU header, never large. */
    private static byte[] content(InputStream in, long size) throws IOException {
        if (size > MAX_HEADER) throw ModelPack.refused("one of its headers is larger than a tar's names can be.");
        byte[] bytes = in.readNBytes((int) size);
        if (bytes.length < size) throw ModelPack.refused("it ends in the middle of a header.");
        skip(in, padded(size) - size);
        return bytes;
    }

    /** A pax header's records, {@code "<length> <key>=<value>\n"} each. */
    private static Map<String, String> pax(byte[] bytes) {
        Map<String, String> records = new HashMap<>();
        int at = 0;
        while (at < bytes.length) {
            int space = at;
            while (space < bytes.length && bytes[space] != ' ') space++;
            int length;
            try {
                length = Integer.parseInt(new String(bytes, at, space - at, StandardCharsets.US_ASCII));
            } catch (NumberFormatException notALength) {
                throw ModelPack.refused("one of its pax headers is malformed.");
            }
            if (length <= space - at || at + length > bytes.length) throw ModelPack.refused("one of its pax headers is malformed.");
            String record = new String(bytes, space + 1, at + length - space - 2, StandardCharsets.UTF_8);
            int equals = record.indexOf('=');
            if (equals > 0) records.put(record.substring(0, equals), record.substring(equals + 1));
            at += length;
        }
        return records;
    }

    private static long parseSize(String size) {
        try {
            long value = Long.parseLong(size.strip());
            if (value < 0) throw new NumberFormatException(size);
            return value;
        } catch (NumberFormatException notASize) {
            throw ModelPack.refused("one of its pax headers gives a size that is not one.");
        }
    }

    private static long padded(long size) { return (size + BLOCK - 1) / BLOCK * BLOCK; }

    private static void skip(InputStream in, long bytes) throws IOException {
        long left = bytes;
        while (left > 0) {
            long skipped = in.skip(left);
            if (skipped <= 0) {
                if (in.read() < 0) throw ModelPack.refused("it ends in the middle of an entry.");
                skipped = 1;
            }
            left -= skipped;
        }
    }

    /** A file's content within the tar: its size, then the end — never the next header. */
    private static final class Bounded extends FilterInputStream {
        private long left;

        Bounded(InputStream in, long size) {
            super(in);
            this.left = size;
        }

        @Override
        public int read() throws IOException {
            if (left <= 0) return -1;
            int b = super.read();
            if (b < 0) throw ModelPack.refused("it ends in the middle of a file.");
            left--;
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            if (left <= 0) return -1;
            int read = super.read(buffer, offset, (int) Math.min(length, left));
            if (read < 0) throw ModelPack.refused("it ends in the middle of a file.");
            left -= read;
            return read;
        }

        @Override
        public long skip(long n) throws IOException {
            long skipped = super.skip(Math.min(n, left));
            left -= skipped;
            return skipped;
        }

        @Override
        public int available() throws IOException { return (int) Math.min(super.available(), left); }

        /** The rest of the file is left to the tar's reader: the stream beneath stays open. */
        @Override
        public void close() {}
    }

    /** A stream that tells how much of it was read: a tar.gz's file or a zip's entry, for the import's progress. */
    private static final class Counting extends FilterInputStream {
        private final long total;
        private final Progress progress;
        long count;

        Counting(InputStream in, long total, Progress progress) {
            super(in);
            this.total = total;
            this.progress = progress;
        }

        @Override
        public int read() throws IOException {
            int b = super.read();
            if (b >= 0) progress.at(++count, total);
            return b;
        }

        @Override
        public int read(byte[] buffer, int offset, int length) throws IOException {
            int read = super.read(buffer, offset, length);
            if (read > 0) progress.at(count += read, total);
            return read;
        }
    }
}
