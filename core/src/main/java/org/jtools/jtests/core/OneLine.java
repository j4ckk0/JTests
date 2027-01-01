package org.jtools.jtests.core;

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

/**
 * A text written on one line, in a generated file's comment or a Markdown table: every kind of line break — the
 * Java and JavaScript ones included — would otherwise end the comment or the row there.
 */
public final class OneLine {

    private static final String LINE_BREAKS = "[\\r\\n\\u2028\\u2029\\u0085]+";

    private OneLine() {}

    /** The text with its line breaks as spaces; none for none. */
    public static String of(String text) {
        return text == null ? "" : text.replaceAll(LINE_BREAKS, " ").strip();
    }

    /** The text as a Markdown table's cell: on one line, its bars escaped. */
    public static String cell(String text) {
        return of(text).replace("|", "\\|");
    }
}
