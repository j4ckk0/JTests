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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The page's elements whose words match the request best: "add the backpack to the cart" finds the "Add to cart" of
 * the Sauce Labs Backpack before the cart's own button. A small model, given these first, has a short choice to make
 * instead of a whole page to read; the model still decides.
 */
final class ElementMatches {

    /** How many elements are put first. */
    static final int SHOWN = 5;

    /** Words that say nothing of which element is meant. */
    private static final Set<String> IGNORED = Set.of("a", "an", "the", "to", "of", "in", "on", "and", "then", "it", "its", "is", "be",
            "for", "with", "at", "by", "from", "into", "that", "this", "my", "check", "verify", "see", "shows", "show", "page", "step");

    private ElementMatches() {}

    /** The elements' lines — "- role \"name\" css=… (of \"item\")" — sharing the most words with the request, best first. */
    static List<String> best(String request, String elements) {
        Set<String> wanted = words(request);
        record Scored(String line, int score, int order) {}
        List<Scored> scored = new ArrayList<>();
        String[] lines = elements.split("\n");
        for (int i = 0; i < lines.length; i++) {
            Set<String> found = words(lines[i].replaceAll("css=\\S+", ""));
            found.retainAll(wanted);
            if (!found.isEmpty()) scored.add(new Scored(lines[i].strip(), found.size(), i));
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed().thenComparingInt(Scored::order));
        return scored.stream().limit(SHOWN).map(Scored::line).toList();
    }

    /** A text's words that can name an element, in lower case, a plural's "s" left out. */
    private static Set<String> words(String text) {
        Set<String> words = new LinkedHashSet<>();
        for (String word : text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (word.length() < 2 || IGNORED.contains(word)) continue;
            words.add(word.length() > 3 && word.endsWith("s") ? word.substring(0, word.length() - 1) : word);
        }
        return words;
    }
}
