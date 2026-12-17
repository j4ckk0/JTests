package org.jtools.jtests.api;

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

import static org.jtools.jtests.api.ApiBodies.text;

import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.logging.Logger;

import org.jtools.framework.server.Answer;
import org.jtools.framework.server.Exchange;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.movie.FfmpegChoice;
import org.jtools.jtests.core.movie.FfmpegRelease;
import org.jtools.jtests.core.movie.MovieFormat;

/**
 * The FFmpeg that writes and converts the demos' movies, for Build's Movie… and the Demos view alike: which one is in
 * use, the one chosen, the build JTests downloads on the user's request. Each route answers the FFmpeg's state.
 */
final class FfmpegApi {
    private static final Logger LOG = Logger.getLogger(FfmpegApi.class.getName());

    /**
     * The FFmpeg that writes a movie as MP4 or WebM, and the formats it may be written as: the FFmpeg in use, the one
     * chosen, the build JTests downloads and its download.
     */
    static final String FFMPEG = WebServer.API + "/ffmpeg";
    static final String CHOOSE = WebServer.API + "/ffmpeg/choose";
    static final String DOWNLOAD = WebServer.API + "/ffmpeg/download";
    static final String CANCEL = WebServer.API + "/ffmpeg/download/cancel";

    private FfmpegApi() {}

    static void endpoints(WebServer server, JTests application) {
        server.get(FFMPEG, ffmpeg(ex -> {}, application))
                // {"path": "/opt/ffmpeg/bin"}: its program or the folder holding it; "" goes back to the downloaded or the PATH's
                .post(CHOOSE, ffmpeg(ex -> application.ffmpeg().choose(text(ex.jsonObject(), "path")), application))
                .post(DOWNLOAD, ffmpeg(ex -> application.ffmpeg().startDownload(), application))
                .post(CANCEL, ffmpeg(ex -> application.ffmpeg().cancelDownload(), application));
    }

    /** What a call on the FFmpeg does, before its state is answered. */
    @FunctionalInterface
    private interface FfmpegCall {
        void call(Exchange ex) throws Exception;
    }

    /** The endpoint of a call on the FFmpeg: its state after it; a refusal of JTests' a 409 {@code {"error"}}, in the page's language. */
    private static WebServer.Endpoint ffmpeg(FfmpegCall call, JTests application) {
        return ex -> {
            try {
                call.call(ex);
                return ffmpeg(application, ex.language());
            } catch (JTestsException refused) {
                LOG.info(() -> ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " refused: " + refused.getMessage());
                Map<String, Object> out = Json.obj();
                out.put("error", refused.said().in(ex.language()));
                return Answer.json(409, out);
            }
        };
    }

    /**
     * The FFmpeg as the page shows it: the one in use — {@code source} chosen, downloaded or path, its program, whether
     * its MP4 holds H.264, which browsers play —, the formats it lets a movie be written as, the program chosen, the
     * build JTests downloads here (its size; none on another platform) and its download, and where to get one.
     */
    static Map<String, Object> ffmpeg(JTests application, Locale language) {
        FfmpegChoice choice = application.ffmpeg();
        Map<String, Object> out = Json.obj();
        out.put("inUse", choice.inUse().map(inUse -> {
            Map<String, Object> used = Json.obj();
            used.put("source", inUse.source().name().toLowerCase(Locale.ROOT));
            used.put("program", inUse.ffmpeg().program().toString());
            used.put("h264", inUse.ffmpeg().writesH264());
            return used;
        }).orElse(null));
        out.put("formats", application.movieFormats().stream().map(MovieFormat::extension).toList());
        out.put("chosen", choice.chosen().map(Path::toString).orElse(null));
        out.put("downloadSize", choice.downloadable().map(FfmpegRelease::size).orElse(null));
        FfmpegChoice.Download download = choice.download();
        Map<String, Object> downloading = Json.obj();
        downloading.put("status", download.status().name().toLowerCase(Locale.ROOT));
        downloading.put("done", download.done());
        downloading.put("total", download.total());
        downloading.put("failure", download.failure() == null ? null : download.failure().in(language));
        out.put("download", downloading);
        out.put("buildPage", FfmpegRelease.page());
        out.put("whereToGet", FfmpegChoice.WHERE_TO_GET);
        return out;
    }
}
