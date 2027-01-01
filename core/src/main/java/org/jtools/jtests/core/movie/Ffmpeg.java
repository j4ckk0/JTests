package org.jtools.jtests.core.movie;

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
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

import javax.imageio.ImageIO;

/**
 * An FFmpeg of the user's — the one they chose, the one JTests downloaded on their request ({@link FfmpegChoice}), or
 * the one of their PATH; never one of Playwright's, nor carried by JTests —, run as a program of its own to write a
 * film as MP4 or WebM, and to convert a movie into another format, GIF included. JTests asks for no codec: the build
 * writes each container with its own default, under its own licence and patents. A film's frames go to its standard
 * input, ten a second.
 */
public final class Ffmpeg {
    /** Frames a second written: a demo's pointer moves smoothly enough, and a still page costs little. */
    static final int FPS = 10;
    private static final Duration ASKED = Duration.ofSeconds(15);
    /** WebM holds VP8, VP9 or AV1: a build without any of their encoders cannot write it. */
    private static final Set<String> WEBM_ENCODERS = Set.of("libvpx", "libvpx-vp9", "libaom-av1", "libsvtav1", "librav1e");

    private final Path program;
    /** The lists programs answered, by program, its file's date and size, and the list asked. */
    private static final Map<String, String> LISTS = new ConcurrentHashMap<>();

    Ffmpeg(Path program) {
        this.program = program;
    }

    /** The ffmpeg of the user's PATH; empty when there is none. */
    public static Optional<Ffmpeg> onPath() {
        return in(System.getenv("PATH"));
    }

    /** The first ffmpeg of that PATH, folders separated as the system separates them. */
    static Optional<Ffmpeg> in(String path) {
        if (path == null) return Optional.empty();
        String name = System.getProperty("os.name", "").startsWith("Windows") ? "ffmpeg.exe" : "ffmpeg";
        for (String folder : path.split(File.pathSeparator)) {
            if (folder.isBlank()) continue;
            Path candidate = Path.of(folder.strip()).resolve(name);
            if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) return Optional.of(new Ffmpeg(candidate));
        }
        return Optional.empty();
    }

    public Path program() { return program; }

    /** What the program says it is, its first line: {@code ffmpeg version 9.1 …}; refused when it is no FFmpeg. */
    String version() throws IOException {
        String first = ask("-version").lines().findFirst().orElse("").strip();
        if (!first.startsWith("ffmpeg version ")) throw new IOException(program + " does not answer as an FFmpeg does.");
        return first;
    }

    /**
     * Whether its MP4 holds H.264, which web browsers play: FFmpeg writes it so with x264 only, else MPEG-4 Part 2,
     * which players such as VLC play and browsers do not.
     */
    public boolean writesH264() {
        try {
            return names(ask("-encoders"), "V").contains("libx264");
        } catch (IOException notAnswered) {
            return false;
        }
    }

    /** What this build writes of MP4 and WebM: none when it does not answer. */
    public Set<MovieFormat> formats() {
        Set<MovieFormat> formats = EnumSet.noneOf(MovieFormat.class);
        try {
            Set<String> muxers = names(ask("-muxers"), "E");
            Set<String> encoders = names(ask("-encoders"), "V");
            if (muxers.contains("mp4")) formats.add(MovieFormat.MP4);
            if (muxers.contains("webm") && encoders.stream().anyMatch(WEBM_ENCODERS::contains)) formats.add(MovieFormat.WEBM);
        } catch (IOException notAnswered) {
            return Set.of();
        }
        return formats;
    }

    /**
     * The names a list of FFmpeg's gives, of the lines whose flags hold {@code flag}: " E mp4  MP4 (MPEG-4 Part 14)",
     * " V....D libx264  …"; a line may name several, "matroska,webm".
     */
    static Set<String> names(String listed, String flag) {
        Set<String> names = new HashSet<>();
        for (String line : listed.split("\\R")) {
            String[] words = line.strip().split("\\s+");
            if (words.length < 2 || !words[0].matches("[A-Za-z.]{1,8}") || !words[0].contains(flag) || !words[1].matches("[\\w.,-]+")) continue;
            names.addAll(List.of(words[1].split(",")));
        }
        return names;
    }

    /**
     * What the program answers to {@code what}, within {@link #ASKED}: written to a file, not read as it comes, so
     * that a program that never ends is not waited for. Its lists are kept while the program's file is the same — the
     * dialog reads them again as it follows a download.
     */
    private String ask(String what) throws IOException {
        String kept = program + "|" + Files.getLastModifiedTime(program).toMillis() + "|" + Files.size(program) + "|" + what;
        if (!what.equals("-version")) {
            String known = LISTS.get(kept);
            if (known != null) return known;
        }
        Path said = Files.createTempFile("jtests-ffmpeg-", ".txt");
        try {
            Process process = new ProcessBuilder(program.toString(), "-hide_banner", what).redirectErrorStream(true)
                    .redirectOutput(said.toFile()).start();
            process.getOutputStream().close();
            try {
                if (!process.waitFor(ASKED.toSeconds(), TimeUnit.SECONDS)) {
                    process.destroyForcibly();
                    throw new IOException(program + " did not answer " + what + " in " + ASKED.toSeconds() + " s.");
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("interrupted");
            }
            String answer = Files.readString(said, StandardCharsets.UTF_8);
            if (!what.equals("-version") && process.exitValue() == 0) LISTS.put(kept, answer);
            return answer;
        } finally {
            Files.deleteIfExists(said);
        }
    }

    /** A frame's JPEG at the first frame's size: as it is, or fitted to it — FFmpeg's stream keeps one size. */
    private static byte[] atFilmSize(Film.Shot shot, Film.Shot first) throws IOException {
        if (shot.width() == first.width() && shot.height() == first.height()) return Files.readAllBytes(shot.jpeg());
        ByteArrayOutputStream fitted = new ByteArrayOutputStream();
        if (!ImageIO.write(Film.fitted(shot, first.width(), first.height()), "jpg", fitted)) throw new IOException("no JPEG writer");
        return fitted.toByteArray();
    }

    /**
     * Writes the film as {@code format} to {@code out}: its frames, ten a second, each shown until the next was
     * painted. What FFmpeg says of a failure is in the exception.
     */
    public void write(Film film, MovieFormat format, Path out) throws IOException {
        if (format == MovieFormat.GIF) throw new IllegalArgumentException("JTests writes a GIF itself.");
        List<Film.Shot> shots = film.shots();
        long ended = film.ended();
        if (shots.isEmpty() || ended < 0) throw new IOException("The film has no frame, or has not ended.");
        long start = shots.getFirst().millis();
        long frames = Math.max(1, (ended - start) * FPS / 1000);
        List<String> command = new ArrayList<>(List.of(program.toString(), "-hide_banner", "-loglevel", "error", "-y",
                // the frames as JTests passes them: JPEG pictures one after another, ten a second
                "-f", "image2pipe", "-c:v", "mjpeg", "-framerate", Integer.toString(FPS), "-i", "-"));
        command.addAll(videoOptions(format));
        command.addAll(List.of("-f", format.extension(), out.toString()));
        run(command, frameStream -> {
            int shown = 0;
            byte[] picture = Files.readAllBytes(shots.getFirst().jpeg());
            for (long frame = 0; frame < frames; frame++) {
                long at = start + frame * 1000 / FPS;
                int before = shown;
                while (shown + 1 < shots.size() && shots.get(shown + 1).millis() <= at) shown++;
                if (shown != before) picture = atFilmSize(shots.get(shown), shots.getFirst());
                frameStream.write(picture);
            }
        }, Duration.ofMinutes(5).plusMillis(2 * (ended - start)));
    }

    /** The formats it converts a movie into: those of {@link #formats()}, and GIF when it has GIF's muxer and encoder. */
    public Set<MovieFormat> conversions() {
        Set<MovieFormat> formats = EnumSet.noneOf(MovieFormat.class);
        formats.addAll(formats());
        try {
            if (names(ask("-muxers"), "E").contains("gif") && names(ask("-encoders"), "V").contains("gif")) formats.add(MovieFormat.GIF);
        } catch (IOException notAnswered) {
            return Set.of();
        }
        return formats;
    }

    /** Writes the movie {@code in} again as {@code format} to {@code out}: a demo's movie in another format. */
    public void convert(Path in, MovieFormat format, Path out) throws IOException {
        List<String> command = new ArrayList<>(List.of(program.toString(), "-hide_banner", "-loglevel", "error", "-y", "-i", in.toString()));
        // a GIF's 256 colours chosen from the movie's own, and played over and over as JTests' own GIFs are
        if (format == MovieFormat.GIF) command.addAll(List.of("-vf", "split[a][b];[a]palettegen[p];[b][p]paletteuse", "-loop", "0"));
        else command.addAll(videoOptions(format));
        command.addAll(List.of("-f", format.extension(), out.toString()));
        run(command, null, Duration.ofMinutes(10));
    }

    /** An MP4's or a WebM's options: what every player reads, and a page's text kept sharp. */
    private List<String> videoOptions(MovieFormat format) {
        // even sizes and 4:2:0 colours: what every player of an MP4 or a WebM reads
        List<String> options = new ArrayList<>(List.of("-vf", "scale=trunc(iw/2)*2:trunc(ih/2)*2", "-pix_fmt", "yuv420p"));
        // an MP4 without x264 is MPEG-4 Part 2, whose default bitrate blurs a page's text: its quality asked instead
        if (format == MovieFormat.MP4 && !writesH264()) options.addAll(List.of("-q:v", "3"));
        return options;
    }

    /** What is written to FFmpeg's standard input. */
    @FunctionalInterface
    private interface Input {
        void writeTo(OutputStream in) throws IOException;
    }

    /**
     * Runs FFmpeg with {@code command}, its standard input written by {@code input} — none, closed at once —, for
     * {@code longest} at most. What FFmpeg says of a failure is in the exception.
     */
    private void run(List<String> command, Input input, Duration longest) throws IOException {
        Path said = Files.createTempFile("jtests-ffmpeg-", ".txt");
        try {
            Process process = new ProcessBuilder(command).redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .redirectError(said.toFile()).start();
            IOException broken = null;
            try (OutputStream in = new BufferedOutputStream(process.getOutputStream(), 1 << 16)) {
                if (input != null) input.writeTo(in);
            } catch (IOException stoppedReading) {
                // ffmpeg stopped reading: what it said says why
                broken = stoppedReading;
            }
            int exit;
            try {
                if (!process.waitFor(longest.toMillis(), TimeUnit.MILLISECONDS)) {
                    process.destroyForcibly();
                    throw new IOException("ffmpeg did not finish the movie in " + longest.toMinutes() + " min.");
                }
                exit = process.exitValue();
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                process.destroyForcibly();
                throw new IOException("interrupted");
            }
            if (exit != 0 || broken != null) {
                List<String> lines = Files.readAllLines(said, StandardCharsets.UTF_8);
                String last = String.join(" ", lines.subList(Math.max(0, lines.size() - 3), lines.size())).strip();
                throw new IOException("ffmpeg could not write the movie (exit " + (broken != null && exit == 0 ? "on a broken pipe" : exit) + ")"
                        + (last.isEmpty() ? "." : ": " + last), broken);
            }
        } finally {
            Files.deleteIfExists(said);
        }
    }
}
