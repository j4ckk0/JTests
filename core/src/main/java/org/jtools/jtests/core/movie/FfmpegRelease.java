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

import java.util.List;
import java.util.Optional;

import org.jtools.jtests.core.Platform;

/**
 * The FFmpeg build JTests downloads on the user's request, one pinned for each platform: BtbN's FFmpeg-Builds, which
 * ffmpeg.org's download page links — the FFmpeg project publishes its source only —, FFmpeg 9.1 in its LGPL variant,
 * of a month's last build, which BtbN keeps two years. An archive is taken only when its SHA-256 is this one.
 *
 * @param platform the platform it runs on, as {@link Platform#id()} says it
 * @param archive  the archive's file name; without its extension, the folder it holds its files in
 * @param sha256   its SHA-256, as GitHub gives it for the release's file
 * @param size     its size in bytes
 */
public record FfmpegRelease(String platform, String archive, String sha256, long size) {

    /** The release's tag: the last build of November 2026. */
    static final String TAG = "autobuild-2026-11-30-12-45";

    static final List<FfmpegRelease> PINNED = List.of(
            new FfmpegRelease("linux", "ffmpeg-n9.1-7-gb19b76de55-linux64-lgpl-9.1.tar.xz",
                    "bf268ec74d429d326b1aabcce78012d463f383ada0a2d1c438f9343a753cb1d6", 58_722_972L),
            new FfmpegRelease("windows", "ffmpeg-n9.1-7-gb19b76de55-win64-lgpl-9.1.zip",
                    "b6542fbb6d391bab3c52f77210e2403b3804b90241c3099f8497d8f4ca772536", 178_485_182L));

    /** Where the archive is downloaded from. */
    String url() { return "https://github.com/BtbN/FFmpeg-Builds/releases/download/" + TAG + "/" + archive; }

    /** The release's page: what it was built from, its other archives. */
    public static String page() { return "https://github.com/BtbN/FFmpeg-Builds/releases/tag/" + TAG; }

    /** The folder the archive holds its files in, and JTests keeps them in: its name without its extension. */
    String name() { return archive.replaceFirst("\\.(tar\\.xz|zip)$", ""); }

    boolean isZip() { return archive.endsWith(".zip"); }

    /** The program's file, as its platform names it. */
    String program() { return platform.equals(Platform.WINDOWS_X64.id()) ? "ffmpeg.exe" : "ffmpeg"; }

    /** Of those releases — the pinned ones, or a test's —, the one for this platform; none on another. */
    static Optional<FfmpegRelease> forThisPlatform(List<FfmpegRelease> releases) {
        String here = Platform.current().map(Platform::id).orElse("");
        return releases.stream().filter(release -> release.platform().equals(here)).findFirst();
    }
}
