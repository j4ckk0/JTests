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

import java.util.Locale;

/**
 * What a demo's movie is written as: an animated GIF JTests writes itself, or MP4 and WebM, which the user's FFmpeg
 * writes; FFmpeg also converts a movie from one to another.
 */
public enum MovieFormat {
    GIF("gif", "image/gif"),
    MP4("mp4", "video/mp4"),
    WEBM("webm", "video/webm");

    private final String extension;
    private final String contentType;

    MovieFormat(String extension, String contentType) {
        this.extension = extension;
        this.contentType = contentType;
    }

    /** The file's extension, and FFmpeg's name of its container. */
    public String extension() { return extension; }

    public String contentType() { return contentType; }

    /** The format of that name, "gif", "mp4" or "webm", case aside; null for any other. */
    public static MovieFormat named(String name) {
        for (MovieFormat format : values()) {
            if (format.extension.equals(name == null ? "" : name.toLowerCase(Locale.ROOT))) return format;
        }
        return null;
    }
}
