package org.jtools.jtests.api;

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

import static org.jtools.jtests.api.ApiBodies.text;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.sun.net.httpserver.HttpExchange;

import org.jtools.framework.server.Http;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.movie.MovieFolder;
import org.jtools.jtests.core.movie.MovieFormat;

/** The Demos view's routes: the demos' movies written, played in the page, deleted, and converted by FFmpeg. */
final class DemosApi {
    static final String DEMOS = WebServer.API + "/demos";
    static final String DELETE = WebServer.API + "/demos/delete";
    static final String CONVERT = WebServer.API + "/demos/convert";
    /** A movie: played in the page, a part of it at a time as a video element asks; downloaded when asked with {@code download}. */
    static final String FILE = WebServer.API + "/demos/file";
    private static final Pattern RANGE = Pattern.compile("bytes=(\\d*)-(\\d*)");

    private DemosApi() {}

    static void endpoints(WebServer server, JTests application) {
        SaidRoutes.on(server).get(DEMOS, ex -> demos(application, ex.language()))
                .post(DELETE, ex -> {
                    application.deleteMovie(text(ex.jsonObject(), "name"));
                    return demos(application, ex.language());
                })
                .post(CONVERT, ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.convertMovie(text(body, "name"), MovieFormat.named(text(body, "format")));
                    return demos(application, ex.language());
                })
                .handle(FILE, ex -> served(ex, application));
    }

    /**
     * The movies, newest first — file, test, when its demo began, format, size —, the last conversion asked and how
     * it went, and the formats the FFmpeg in use converts to: none without one.
     */
    static Map<String, Object> demos(JTests application, Locale language) {
        Map<String, Object> out = Json.obj();
        out.put("movies", application.movies().stream().map(movie -> {
            Map<String, Object> one = Json.obj();
            one.put("fileName", movie.fileName());
            one.put("test", movie.test());
            one.put("when", movie.when().toString());
            one.put("format", movie.format().extension());
            one.put("size", movie.size());
            return one;
        }).toList());
        MovieFolder.Conversion conversion = application.movieConversion();
        if (conversion == null) {
            out.put("conversion", null);
        } else {
            Map<String, Object> one = Json.obj();
            one.put("from", conversion.from());
            one.put("to", conversion.to());
            one.put("status", conversion.status().name().toLowerCase(Locale.ROOT));
            one.put("failure", conversion.failure() == null ? null : conversion.failure().in(language));
            out.put("conversion", one);
        }
        out.put("conversions", application.movieConversions().stream().sorted().map(MovieFormat::extension).toList());
        return out;
    }

    /** A movie served: the whole file, or the bytes a range asks — a video element seeks so —; an attachment when downloaded. */
    private static void served(HttpExchange ex, JTests application) throws IOException {
        if (!Http.METHOD_GET.equals(ex.getRequestMethod())) {
            ex.getResponseHeaders().set("Allow", Http.METHOD_GET);
            Http.error(ex, 405, "GET only");
            return;
        }
        Path file;
        try {
            file = application.movieFile(Http.query(ex, "name"));
        } catch (JTestsException refused) {
            Http.error(ex, 404, refused.getMessage());
            return;
        }
        String name = file.getFileName().toString();
        long size = Files.size(file);
        ex.getResponseHeaders().set("Content-Type", MovieFormat.named(name.substring(name.lastIndexOf('.') + 1)).contentType());
        if (Http.query(ex, "download") != null) ex.getResponseHeaders().set("Content-Disposition", "attachment; filename=\"" + name + "\"");
        ex.getResponseHeaders().set("Accept-Ranges", "bytes");
        long first = 0;
        long last = size - 1;
        String asked = ex.getRequestHeaders().getFirst("Range");
        Matcher range = asked == null ? null : RANGE.matcher(asked.strip());
        if (range != null && range.matches() && !(range.group(1).isEmpty() && range.group(2).isEmpty())) {
            if (range.group(1).isEmpty()) {
                // "bytes=-500": the last 500
                first = Math.max(0, size - Long.parseLong(range.group(2)));
            } else {
                first = Long.parseLong(range.group(1));
                if (!range.group(2).isEmpty()) last = Math.min(last, Long.parseLong(range.group(2)));
            }
            if (first > last || first >= size) {
                ex.getResponseHeaders().set("Content-Range", "bytes */" + size);
                Http.error(ex, 416, "Range not satisfiable");
                return;
            }
            ex.getResponseHeaders().set("Content-Range", "bytes " + first + "-" + last + "/" + size);
            ex.sendResponseHeaders(206, last - first + 1);
        } else {
            ex.sendResponseHeaders(200, size);
        }
        try (InputStream in = Files.newInputStream(file); OutputStream out = ex.getResponseBody()) {
            in.skipNBytes(first);
            long left = last - first + 1;
            byte[] buffer = new byte[1 << 16];
            while (left > 0) {
                int read = in.read(buffer, 0, (int) Math.min(buffer.length, left));
                if (read < 0) break;
                out.write(buffer, 0, read);
                left -= read;
            }
        }
    }
}
