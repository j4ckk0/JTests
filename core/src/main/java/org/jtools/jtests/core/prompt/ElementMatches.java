package org.jtools.jtests.core.prompt;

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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The page's elements whose words match the request best: "add the backpack to the cart" finds the "Add to cart" of
 * the Sauce Labs Backpack before the cart's own button. A small model, given these first, has a short choice to make
 * instead of a whole page to read; the model still decides. A word counts in English and in French alike
 * ({@link SameWords}): "envoie le message" finds the button "Send". Of elements matching as many words, the one the
 * request's first word names comes first — its verb: "send the message" is the button "Send" before the field
 * "Message".
 */
final class ElementMatches {

    /** How many elements are put first. */
    static final int SHOWN = 5;

    /** Words that say nothing of which element is meant: the small words, and the verbs of looking and going. */
    private static final Set<String> IGNORED = Set.of("a", "an", "the", "to", "of", "in", "on", "and", "then", "it", "its", "is", "be",
            "for", "with", "at", "by", "from", "into", "that", "this", "my", "check", "verify", "see", "shows", "show", "page", "step",
            "le", "la", "les", "du", "de", "des", "un", "une", "au", "aux", "et", "puis", "dans", "sur", "pour", "avec", "mon", "ma", "mes",
            "ce", "cette", "verifie", "voir", "montre", "affiche", "open", "ouvre", "ouvrir", "go", "va", "aller");

    private ElementMatches() {}

    /** The elements' lines — "- role \"name\" css=… (of \"item\")" — sharing the most words with the request, best first. */
    static List<String> best(String request, String elements) {
        List<String> asked = words(request);
        List<List<String>> wanted = asked.stream().map(word -> {
            List<String> forms = new ArrayList<>(List.of(word));
            forms.addAll(SameWords.others(word));
            return forms;
        }).toList();
        record Scored(String line, int score, boolean verb, int order) {}
        List<Scored> scored = new ArrayList<>();
        String[] lines = elements.split("\n");
        for (int i = 0; i < lines.length; i++) {
            List<String> found = words(lines[i].replaceAll("css=\\S+", ""));
            int score = 0;
            boolean verb = false;
            for (int w = 0; w < wanted.size(); w++) {
                if (wanted.get(w).stream().anyMatch(form -> found.stream().anyMatch(word -> same(form, word)))) {
                    score++;
                    verb |= w == 0;
                }
            }
            if (score > 0) scored.add(new Scored(lines[i].strip(), score, verb, i));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparing(Scored::verb, Comparator.reverseOrder())
                .thenComparingInt(Scored::order));
        return scored.stream().limit(SHOWN).map(Scored::line).toList();
    }

    /** Whether an element's word is that form of a request's word: the same, or begun by a stem of five letters or more. */
    private static boolean same(String form, String word) {
        return word.equals(form) || form.length() >= 5 && word.startsWith(form);
    }

    /** A text's words that can name an element, in lower case without accents, a plural's "s" left out, each once. */
    private static List<String> words(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        List<String> words = new ArrayList<>();
        for (String word : plain.split("[^\\p{L}\\p{N}]+")) {
            if (word.length() < 2 || IGNORED.contains(word)) continue;
            String one = word.length() > 3 && word.endsWith("s") ? word.substring(0, word.length() - 1) : word;
            if (!words.contains(one)) words.add(one);
        }
        return words;
    }
}
