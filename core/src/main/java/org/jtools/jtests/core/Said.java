package org.jtools.jtests.core;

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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.UnaryOperator;
import java.util.stream.Collectors;

import org.jtools.framework.support.Catalogue;
import org.jtools.framework.support.Texts;

/**
 * A sentence JTests says — in the chat, in a refusal — kept as its key and its values rather than as words, so that it
 * is written in the language of the page that reads it, each time it is read: the language chosen in Settings then
 * changes the chat's lines already said. A value is shown as it is (a step's number, the user's or the model's words,
 * a site's name), or is itself a sentence, written in the same language. Words JTests did not write are said
 * {@link #asIs}. English is the default: {@link #english} is what the log, the tests and {@link #toString} read.
 *
 * <p>The sentences are {@code said.properties} (English) and {@code said_fr.properties} beside this class; the
 * page's own words are the api's catalogue. SaidTextsTest keeps both languages alike and every key used.
 */
public record Said(String key, Integer count, String text, List<Object> values) {

    /** JTests' sentences, in English (the default) and in French. */
    public static final Catalogue SENTENCES = Catalogue.load(Said.class, "org.jtools.jtests.core.said", Locale.ENGLISH, Locale.FRENCH);

    public Said {
        values = List.copyOf(values);
        if ((key == null) == (text == null)) throw new IllegalArgumentException("a sentence has a key or a text, not both");
    }

    /** The sentence of that key, its {@code {0}}, {@code {1}}… those values. */
    public static Said of(String key, Object... values) {
        return new Said(Objects.requireNonNull(key), null, null, List.of(values));
    }

    /**
     * A count's sentence: {@code key.one} or {@code key.other} by the language's rule (French says one for 0 and 1),
     * the count as {@code {0}} and the values after it.
     */
    public static Said count(String key, int n, Object... values) {
        return new Said(Objects.requireNonNull(key), n, null, List.of(values));
    }

    /** Words JTests did not write — the user's, the model's, the site's, an error's — said as they are, in any language. */
    public static Said asIs(String text) {
        return new Said(null, null, Objects.requireNonNull(text), List.of());
    }

    /** Sentences said one after the other, a space between them. */
    public static Said sentences(Said... sentences) {
        return joined(" ", List.of(sentences));
    }

    /** Parts said one after the other, that separator between them: "step 2 should check: …; step 4 should check: …". */
    public static Said joined(String separator, List<Said> parts) {
        if (parts.isEmpty()) return asIs("");
        return new Said(null, null, separator, List.copyOf(parts));
    }

    /** The sentence in that language: the default's when JTests does not speak it. */
    public String in(Locale language) {
        return in(SENTENCES.of(language));
    }

    public String in(Texts texts) {
        if (text != null) {
            if (values.isEmpty()) return text;
            return values.stream().map(value -> shown(value, texts)).collect(Collectors.joining(text));
        }
        Object[] shown = values.stream().map(value -> shown(value, texts)).toArray();
        return count == null ? texts.t(key, shown) : texts.tn(key, count, shown);
    }

    /** Says nothing: no text, no key — what a state with no message holds. */
    public static final Said NOTHING = new Said(null, null, "", List.of());

    public boolean isEmpty() {
        return key == null && text.isEmpty() && values.isEmpty();
    }

    public String english() {
        return in(SENTENCES.defaultLanguage());
    }

    /** The same sentence, every value and every text in it that JTests did not write passed through {@code scrub}. */
    public Said scrubbed(UnaryOperator<String> scrub) {
        List<Object> clean = new ArrayList<>(values.size());
        for (Object value : values) {
            clean.add(value instanceof Said said ? said.scrubbed(scrub) : value instanceof String string ? scrub.apply(string) : value);
        }
        // a text with values is the separator of parts: JTests' own
        return new Said(key, count, text == null || !values.isEmpty() ? text : scrub.apply(text), clean);
    }

    @Override
    public String toString() {
        return english();
    }

    private static String shown(Object value, Texts texts) {
        return value instanceof Said said ? said.in(texts) : String.valueOf(value);
    }
}
