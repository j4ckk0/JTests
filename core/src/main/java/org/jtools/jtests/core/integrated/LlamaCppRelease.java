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
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.Said;

/**
 * The llama.cpp release JTests installs its server from, one build pinned: for each platform, its archive as llama.cpp
 * publishes it on GitHub — its name, its address, its SHA-256 as the release gives it —, which files of it the server
 * needs, and the licences that go with them. An archive is taken only when its sum is this one: the import reads a
 * file of the user's as it reads any file it did not write. externals.conf names the same archives, for the build
 * (LlamaCppReleaseTest checks they agree).
 *
 * <p>Of an archive's files, only the server and what it loads — the libraries it links, ggml's CPU back ends it picks
 * among as it starts, and on Windows LLVM's OpenMP runtime with its licence —, as the model packs carry them
 * (app/pom.xml). The archives carry llama.cpp's licence on Linux only, and none of what its server compiles in: JTests
 * carries those texts, as llama.cpp's repository holds them at that build — llama.cpp's, cpp-httplib's,
 * nlohmann/json's, and on Windows BoringSSL's, which Linux takes from the system (libssl.so.3).
 *
 * @param build    llama.cpp's build, its release's tag: {@code b10896}
 * @param platform the platform its server runs on, as a distribution's name says it
 * @param archive  the archive's file name
 * @param sha256   its SHA-256, as the release publishes it
 * @param size     its size in bytes
 * @param folder   the folder the archive holds its files in, with its slash; empty when they are at its root
 * @param files    the names of the files and links the server needs, at the archive's root or its folder's
 * @param licences the licence texts JTests carries for it, by their names
 */
record LlamaCppRelease(String build, String platform, String archive, String sha256, long size, String folder, Pattern files, List<String> licences) {

    /** The build JTests installs. */
    static final String BUILD = "b10896";
    /** Where JTests' copies of the licences are, among its resources. */
    private static final String LICENCES = "llama.cpp/";
    /** A llama.cpp release's archive, by its name: {@code llama-b10896-bin-ubuntu-x64.tar.gz}. */
    private static final Pattern ARCHIVE = Pattern.compile("llama-b\\d+-bin-[A-Za-z0-9._-]+\\.(?:tar\\.gz|zip)");

    static final List<LlamaCppRelease> PINNED = List.of(
            new LlamaCppRelease(BUILD, "linux", "llama-" + BUILD + "-bin-ubuntu-x64.tar.gz",
                    "92a01f8a882de0d7f71dd8be415d2858810153d6a42a569db0e0f40a66d34a7a", 16_813_547L, "llama-" + BUILD + "/",
                    Pattern.compile("llama-server|libllama-server-impl\\.so|(?:libllama-common|libllama|libmtmd|libggml|libggml-base)\\.so(?:\\.\\d+)*"
                            + "|libggml-cpu-[a-z0-9]+\\.so"),
                    List.of("LICENSE", "LICENSE-cpp-httplib", "LICENSE-jsonhpp")),
            new LlamaCppRelease(BUILD, "windows", "llama-" + BUILD + "-bin-win-cpu-x64.zip",
                    "76ea475e53aba41dd280f84f759706bf2d8822700220edc1d0c6ae145ecf0daf", 18_423_878L, "",
                    Pattern.compile("llama-server\\.exe|(?:llama-server-impl|llama-common|llama|mtmd|ggml|ggml-base)\\.dll|ggml-cpu-[a-z0-9]+\\.dll"
                            + "|libomp\\.dll|LICENSE-LLVM-OpenMP"),
                    List.of("LICENSE", "LICENSE-cpp-httplib", "LICENSE-jsonhpp", "LICENSE-BoringSSL")));

    /** Where the release's archive is downloaded from. */
    String url() { return "https://github.com/ggml-org/llama.cpp/releases/download/" + build + "/" + archive; }

    /** The release's page, which a manifest names as llama.cpp's source. */
    String page() { return "https://github.com/ggml-org/llama.cpp/releases/tag/" + build; }

    /** llama.cpp's server, as its platform names it. */
    String server() { return serverFile(platform); }

    /** llama.cpp's server's file on a platform, by its {@link Platform#id()}: Windows' has its extension. */
    static String serverFile(String platformId) {
        return platformId.equals(Platform.WINDOWS_X64.id()) ? "llama-server.exe" : "llama-server";
    }

    /** The pinned release for this JTests' platform; none on a platform it has no server for. */
    static Optional<LlamaCppRelease> forThisPlatform() { return forThisPlatform(PINNED); }

    /** Of those releases — the pinned ones, or a test's —, the one for this platform. */
    static Optional<LlamaCppRelease> forThisPlatform(List<LlamaCppRelease> releases) {
        String here = Platform.current().map(Platform::id).orElse("");
        return releases.stream().filter(release -> release.platform().equals(here)).findFirst();
    }

    /** Whether a file's name is a llama.cpp release's archive's: {@code llama-b<build>-bin-….tar.gz} or {@code .zip}. */
    static boolean isArchiveName(String fileName) { return ARCHIVE.matcher(fileName).matches(); }

    /**
     * The release an archive of that name is, for this platform; refused, with what to download instead, when it is
     * another build's, or another platform's.
     */
    static LlamaCppRelease of(String fileName, List<LlamaCppRelease> releases) {
        Optional<LlamaCppRelease> here = forThisPlatform(releases);
        if (here.isEmpty()) throw new JTestsException(Said.of("integrated.platform"));
        LlamaCppRelease wanted = here.get();
        if (fileName.equals(wanted.archive())) return wanted;
        for (LlamaCppRelease other : releases) {
            if (fileName.equals(other.archive())) {
                throw new JTestsException(fileName + " is llama.cpp for " + shown(other.platform()) + ", and this JTests runs on "
                        + shown(wanted.platform()) + ": download " + wanted.archive() + " from " + wanted.page() + ".");
            }
        }
        throw new JTestsException(fileName + " is not the llama.cpp JTests installs, build " + wanted.build() + ": download "
                + wanted.archive() + " from " + wanted.page() + ".");
    }

    /** One of the licence texts JTests carries for this build. */
    static InputStream licence(String name) throws IOException {
        InputStream text = LlamaCppRelease.class.getResourceAsStream(LICENCES + name);
        if (text == null) throw new IOException("JTests carries no " + name + " for llama.cpp: it is damaged");
        return text;
    }

    private static String shown(String platform) {
        for (Platform known : Platform.values()) if (known.id().equals(platform)) return known.shown();
        return platform.toLowerCase(Locale.ROOT);
    }
}
