package org.jtools.jtests.core.build.chat;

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

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Step numbers said in words — "step three", "les deux dernières étapes" — or by a step's place — "the second step",
 * "la troisième étape" — written in figures, so that the chat's patterns read one form: "step 3". English and French,
 * up to twenty.
 */
final class SpokenNumbers {

    /** Numbers said in words, up to twenty, in English and French: what a step reference may say instead of figures. */
    private static final List<String> NUMBER_WORDS = List.of("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
            "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty");
    private static final List<String> MOTS_NOMBRES = List.of("", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "onze", "douze",
            "treize", "quatorze", "quinze", "seize", "dix-sept", "dix-huit", "dix-neuf", "vingt");
    /** A number in words: the longest first, "dix-sept" before "dix", "seventeen" before "seven". */
    private static final String NUMBER_WORD = "(?:" + Stream.concat(NUMBER_WORDS.stream(), MOTS_NOMBRES.stream()).filter(word -> !word.isEmpty())
            .distinct().sorted(Comparator.comparingInt(String::length).reversed()).collect(Collectors.joining("|")) + "|une)(?![\\p{L}-])";
    /** The numbers of a step reference: "steps five to seven" — \\b would see no word start in "étapes". */
    private static final Pattern STEP_NUMBER_WORDS = Pattern.compile("(?<![\\p{L}\\d])(?:steps?|[ée]tapes?)\\s+((?:\\d+|" + NUMBER_WORD + ")(?:\\s*(?:,|and|et|&|to|through|thru|-|–|à)\\s*"
            + "(?:\\d+|" + NUMBER_WORD + "))*)");
    /** How many of the first or last steps: "the last two steps", "les deux dernières étapes". */
    private static final Pattern COUNT_WORDS = Pattern.compile("(?<![\\p{L}\\d])(?:(?:last|first|derni[eè]res|premi[eè]res)\\s+(" + NUMBER_WORD + ")|(" + NUMBER_WORD
            + ")\\s+(?:last|first|derni[eè]res|premi[eè]res))\\s+(?:steps|[ée]tapes)(?![\\p{L}\\d])");

    private SpokenNumbers() {}

    /**
     * The message with the numbers of its step references in figures, the rest as it was: "rename step three: Open two
     * carts" is "rename step 3: Open two carts".
     */
    static String inFigures(String asked) {
        String lower = ChatReader.lowered(asked);
        // a letter whose lower case is longer would shift every offset: such a message is read as it is
        if (lower.length() != asked.length()) return asked;
        StringBuilder figures = new StringBuilder(asked);
        List<int[]> words = new ArrayList<>();
        Pattern word = Pattern.compile(NUMBER_WORD);
        for (Pattern reference : List.of(STEP_NUMBER_WORDS, COUNT_WORDS)) {
            Matcher found = reference.matcher(lower);
            while (found.find()) {
                for (int group = 1; group <= found.groupCount(); group++) {
                    if (found.group(group) == null) continue;
                    Matcher each = word.matcher(lower).region(found.start(group), found.end(group));
                    while (each.find()) words.add(new int[] {each.start(), each.end()});
                }
            }
        }
        // replaced from the end, so that the offsets before each stay true
        words.sort((a, b) -> Integer.compare(b[0], a[0]));
        int last = Integer.MAX_VALUE;
        for (int[] span : words) {
            if (span[1] > last) continue;
            String said = lower.substring(span[0], span[1]);
            int number = said.equals("une") ? 1 : NUMBER_WORDS.contains(said) ? NUMBER_WORDS.indexOf(said) : MOTS_NOMBRES.indexOf(said);
            figures.replace(span[0], span[1], String.valueOf(number));
            last = span[0];
        }
        return figures.toString();
    }

    private static final List<String> ORDINALS = List.of("", "first", "second", "third", "fourth", "fifth", "sixth", "seventh", "eighth", "ninth", "tenth", "eleventh",
            "twelfth", "thirteenth", "fourteenth", "fifteenth", "sixteenth", "seventeenth", "eighteenth", "nineteenth", "twentieth");
    private static final List<String> ORDINAUX = List.of("", "premi", "deuxi", "troisi", "quatri", "cinqui", "sixi", "septi", "huiti", "neuvi", "dixi", "onzi", "douzi",
            "treizi", "quatorzi", "quinzi", "seizi", "dix-septi", "dix-huiti", "dix-neuvi", "vingti");
    /** "the 3rd step", "la troisième étape": a step by its place in the list, from the second. */
    private static final Pattern ORDINAL_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:(?:the\\s+)?(?:(" + String.join("|", ORDINALS.subList(2, 21).reversed()) + ")|(\\d+)(?:nd|rd|th))\\s+step(?!s|\\p{L})"
            + "|(?:la\\s+)?(?:(" + String.join("|", ORDINAUX.subList(2, 21).reversed()) + ")[eè]me|(seconde?)|(\\d+)(?:e|[eè]me))\\s+[ée]tape(?!s|\\p{L}))");

    /** A preposition just before a step named by its place: the step is somewhere to go, not the one the verb acts on. */
    private static final Pattern PLACE_BEFORE = Pattern.compile("(?U)(?<!\\p{L})(?:to|on|onto|into|at|through|from|toward|towards|[àa]|vers|jusqu'[àa]|sur|dans)\\s*$");

    /**
     * The steps a message names by their place — "the second step", "la troisième étape" — named by their numbers
     * instead: "step 2", "l'étape 3"; never the first nor the last, which the model reads with the test's steps.
     */
    static String ordinalsInFigures(String asked) {
        String lower = ChatReader.lowered(asked);
        if (lower.length() != asked.length()) return asked;
        // what follows a colon is new words — a caption, what to do —, never a step's
        int colon = lower.indexOf(':');
        Matcher ordinal = ORDINAL_STEP.matcher(lower).region(0, colon < 0 ? lower.length() : colon);
        StringBuilder figures = new StringBuilder();
        int from = 0;
        while (ordinal.find()) {
            int number = ordinal.group(1) != null ? ORDINALS.indexOf(ordinal.group(1)) : ordinal.group(2) != null ? Integer.parseInt(ordinal.group(2))
                    : ordinal.group(3) != null ? ORDINAUX.indexOf(ordinal.group(3)) : ordinal.group(4) != null ? 2 : Integer.parseInt(ordinal.group(5));
            // "move to the second step", "passe à la deuxième étape": a page's own steps, reached, never the test's
            if (number < 2 || PLACE_BEFORE.matcher(lower.substring(0, ordinal.start())).find()) continue;
            figures.append(asked, from, ordinal.start()).append(ordinal.group(1) != null || ordinal.group(2) != null ? "step " : "l'étape ").append(number);
            from = ordinal.end();
        }
        String placed = figures.append(asked.substring(from)).toString();
        // "move the fourth step before the second": the step it goes next to, its "step" left unsaid
        if (placed.equals(asked)) return placed;
        int placedColon = ChatReader.lowered(placed).indexOf(':');
        Matcher bare = BARE_ORDINAL.matcher(ChatReader.lowered(placed)).region(0, placedColon < 0 ? placed.length() : placedColon);
        StringBuilder targets = new StringBuilder();
        from = 0;
        while (bare.find()) {
            int number = bare.group(2) != null ? ORDINALS.indexOf(bare.group(2)) : bare.group(3) != null ? ORDINAUX.indexOf(bare.group(3)) : 2;
            targets.append(placed, from, bare.end(1)).append(bare.group(2) != null ? " step " : " l'étape ").append(number);
            from = bare.end();
        }
        return targets.append(placed.substring(from)).toString();
    }

    /** After "before" or "after", an ordinal alone: "before the second", "après la troisième". */
    private static final Pattern BARE_ORDINAL = Pattern.compile("(?U)(?<!\\p{L})(before|after|avant|apr[eè]s)\\s+(?:the\\s+|la\\s+)?(?:(" + String.join("|", ORDINALS.subList(2, 21).reversed())
            + ")(?:\\s+one)?|(" + String.join("|", ORDINAUX.subList(2, 21).reversed()) + ")[eè]me|(seconde?))(?!\\s*(?:step|[ée]tape)|\\p{L})");
}
