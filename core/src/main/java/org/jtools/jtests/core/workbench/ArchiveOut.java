package org.jtools.jtests.core.workbench;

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

import java.io.BufferedOutputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Stream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * An archive written as it goes, straight to its file — a ready-to-run suite weighs hundreds of megabytes —: a tar.gz,
 * whose entries keep their mode, so that the runtime's, Node.js' and the launcher's executables can run once
 * unpacked on Linux; or a zip, which Windows opens itself. A path is written once, the first time it is given. A file
 * of the disk is read through its symbolic links: a JDK's {@code legal/} holds links to java.base's licences, which
 * must reach the archive as the texts they point to.
 */
abstract sealed class ArchiveOut implements Closeable {

    private final Set<String> written = new HashSet<>();

    /** An archive in that file: a tar.gz, or a zip. */
    static ArchiveOut create(Path file, boolean zip) throws IOException {
        OutputStream out = new BufferedOutputStream(Files.newOutputStream(file), 1 << 16);
        return zip ? new Zip(out) : new TarGz(out);
    }

    /** A file of the disk at that path of the archive; false when the path was written already. */
    final boolean file(String path, Path source, boolean executable) throws IOException {
        if (!written.add(path)) return false;
        long size = Files.size(source);
        try (InputStream content = Files.newInputStream(source)) {
            entry(path, size, executable, content);
        }
        return true;
    }

    /** A text, in UTF-8, at that path of the archive; false when the path was written already. */
    final boolean text(String path, String text, boolean executable) throws IOException {
        if (!written.add(path)) return false;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        entry(path, bytes.length, executable, new ByteArrayInputStream(bytes));
        return true;
    }

    /**
     * Every file under a folder, at that path of the archive and below, each executable as it is on the disk; those
     * {@code left} keeps out, by their path relative to the folder, are left out.
     */
    final void tree(String path, Path folder, Predicate<Path> left) throws IOException {
        List<Path> files;
        try (Stream<Path> walked = Files.walk(folder)) {
            // a link to a file is followed; one to a folder would be a second copy, and none is expected
            files = walked.filter(Files::isRegularFile).filter(file -> !left.test(folder.relativize(file))).sorted().toList();
        }
        for (Path file : files) {
            file(path + "/" + folder.relativize(file).toString().replace('\\', '/'), file, Files.isExecutable(file));
        }
    }

    protected abstract void entry(String path, long size, boolean executable, InputStream content) throws IOException;

    /** The files in a zip, under one folder: what unzipping gives. */
    static byte[] zipped(String folder, Map<String, String> files) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(bytes, StandardCharsets.UTF_8)) {
            for (Map.Entry<String, String> file : files.entrySet()) {
                zip.putNextEntry(new ZipEntry(folder + "/" + file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        } catch (IOException impossible) {
            throw new UncheckedIOException(impossible);
        }
        return bytes.toByteArray();
    }

    /** Copies exactly {@code size} bytes: a file that changed while it was read is refused, not written short. */
    static void copy(InputStream content, OutputStream out, long size) throws IOException {
        byte[] buffer = new byte[1 << 16];
        long left = size;
        while (left > 0) {
            int read = content.read(buffer, 0, (int) Math.min(buffer.length, left));
            if (read < 0) throw new IOException("a file changed while it was read into the archive");
            out.write(buffer, 0, read);
            left -= read;
        }
    }

    /**
     * A POSIX tar (ustar, with a pax header for a path longer than ustar's fields), gzipped: the format
     * {@code tar -xzf} reads everywhere. Each folder gets an entry of its own, 0755, before what it holds.
     */
    static final class TarGz extends ArchiveOut {
        private static final int BLOCK = 512;
        private final OutputStream out;
        private final long mtime = Instant.now().getEpochSecond();
        private final Set<String> folders = new HashSet<>();

        TarGz(OutputStream file) throws IOException {
            this.out = new GZIPOutputStream(file, 1 << 16);
        }

        @Override
        protected void entry(String path, long size, boolean executable, InputStream content) throws IOException {
            for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
                String folder = path.substring(0, slash + 1);
                if (folders.add(folder)) header(folder, 0, 0755, '5');
            }
            header(path, size, executable ? 0755 : 0644, '0');
            copy(content, out, size);
            pad(size);
        }

        private void header(String path, long size, int mode, char type) throws IOException {
            byte[] name = path.getBytes(StandardCharsets.UTF_8);
            byte[] prefix = new byte[0];
            if (name.length > 100) {
                int split = split(path);
                if (split > 0) {
                    prefix = path.substring(0, split).getBytes(StandardCharsets.UTF_8);
                    name = path.substring(split + 1).getBytes(StandardCharsets.UTF_8);
                } else {
                    pax(path);
                    name = Arrays.copyOf(name, 100);
                }
            }
            byte[] header = new byte[BLOCK];
            System.arraycopy(name, 0, header, 0, name.length);
            octal(header, 100, 8, mode);
            octal(header, 108, 8, 0);
            octal(header, 116, 8, 0);
            octal(header, 124, 12, size);
            octal(header, 136, 12, mtime);
            Arrays.fill(header, 148, 156, (byte) ' ');
            header[156] = (byte) type;
            System.arraycopy("ustar\0".getBytes(StandardCharsets.US_ASCII), 0, header, 257, 6);
            header[263] = '0';
            header[264] = '0';
            System.arraycopy(prefix, 0, header, 345, prefix.length);
            long sum = 0;
            for (byte b : header) sum += b & 0xff;
            octal(header, 148, 7, sum);
            header[155] = ' ';
            out.write(header);
        }

        /** Where a long path splits into ustar's prefix (155 bytes) and name (100): at a slash; 0 when none fits. */
        private static int split(String path) {
            for (int slash = path.indexOf('/'); slash > 0; slash = path.indexOf('/', slash + 1)) {
                int prefix = path.substring(0, slash).getBytes(StandardCharsets.UTF_8).length;
                int name = path.substring(slash + 1).getBytes(StandardCharsets.UTF_8).length;
                if (prefix <= 155 && name <= 100 && name > 0) return slash;
            }
            return 0;
        }

        /** A pax extended header giving the whole path, for a path no ustar split holds. */
        private void pax(String path) throws IOException {
            int body = (" path=" + path + "\n").getBytes(StandardCharsets.UTF_8).length;
            int digits = 1;
            while (String.valueOf(body + digits).length() > digits) digits++;
            byte[] record = ((body + digits) + " path=" + path + "\n").getBytes(StandardCharsets.UTF_8);
            header("PaxHeaders/" + Math.abs(path.hashCode()), record.length, 0644, 'x');
            out.write(record);
            pad(record.length);
        }

        private void pad(long size) throws IOException {
            int rest = (int) (size % BLOCK);
            if (rest != 0) out.write(new byte[BLOCK - rest]);
        }

        /** A number in octal, zero-padded, ended by a NUL: as tar writes its fields. */
        private static void octal(byte[] header, int offset, int length, long value) {
            String digits = Long.toOctalString(value);
            if (digits.length() > length - 1) throw new IllegalArgumentException("too large for a tar header: " + value);
            String padded = "0".repeat(length - 1 - digits.length()) + digits;
            System.arraycopy(padded.getBytes(StandardCharsets.US_ASCII), 0, header, offset, length - 1);
            header[offset + length - 1] = 0;
        }

        @Override
        public void close() throws IOException {
            try (out) {
                out.write(new byte[2 * BLOCK]);
            }
        }
    }

    /** A zip, as Windows unpacks it: no mode, which Windows does not use. */
    static final class Zip extends ArchiveOut {
        private final ZipOutputStream out;

        Zip(OutputStream file) {
            this.out = new ZipOutputStream(file, StandardCharsets.UTF_8);
        }

        @Override
        protected void entry(String path, long size, boolean executable, InputStream content) throws IOException {
            out.putNextEntry(new ZipEntry(path));
            copy(content, out, size);
            out.closeEntry();
        }

        @Override
        public void close() throws IOException {
            out.close();
        }
    }
}
