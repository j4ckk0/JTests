package org.jtools.jtests.core.build;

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
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.UnaryOperator;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * What the page has of a request's words, told to a model whose step has none of them: the elements named by the words
 * fewest elements have — "show me the seedlings dashboard": "Seedlings", rather than all those that say "dashboards" —,
 * and the lists that offer what it names as an option, which the page's elements do not say.
 */
final class WordsOnThePage {

    /** How many elements are told: more is a page to read again. */
    static final int TOLD = 3;
    /** The most lists whose options are read. */
    private static final int LISTS = 12;
    private static final int LONGEST_LINE = 200;
    /** The most elements that may have a word for it to tell them. */
    private static final int COMMON = 5;

    private static final Pattern WORD = Pattern.compile("[\\p{L}\\p{N}]{3,}");
    /** Words of a request that name nothing on a page, and that a button may have: "only", "show me". */
    private static final Set<String> NOT_TOLD = Set.of("only", "just", "show", "see", "want", "take", "open", "page", "use", "new",
            "montre", "voir", "veux", "ouvre", "seulement", "utilise", "nouveau", "nouvelle", "not", "pas");

    /**
     * The verbs of acting on an element, which name none — written without accents, as {@link StepWords} reads words.
     * Not those that are buttons' names too: search, save, send, log out.
     */
    static final Set<String> ACTING = Set.of("type", "enter", "fill", "click", "press", "tap", "write",
            "saisis", "saisir", "tape", "taper", "ecris", "ecrire", "clique", "cliquer", "remplis", "remplir", "appuie", "appuyer");

    private WordsOnThePage() {}

    /** The elements that have the request's rarest words, as the page's elements list them, the best first; none when nothing has any. */
    static List<String> elements(String request, List<String> value, String elements) {
        List<String> asked = StepWords.each(request).stream().filter(word -> !NOT_TOLD.contains(word) && !value.contains(word)
                && !ACTING.contains(word)).toList();
        record Line(String text, List<String> words, int order) {}
        List<Line> lines = new ArrayList<>();
        for (PageElement element : PageElement.read(elements)) {
            if (!element.name().isBlank()) lines.add(new Line(element.line(), StepWords.words(element.name()), lines.size()));
        }
        double[] scores = new double[lines.size()];
        for (String word : asked) {
            List<String> forms = StepWords.words(word);
            List<Line> having = lines.stream().filter(line -> StepWords.shares(forms, line.words())).toList();
            // a word many elements have tells none of them apart
            if (having.size() > COMMON) continue;
            for (Line line : having) scores[line.order()] += 1.0 / having.size();
        }
        return lines.stream().filter(line -> scores[line.order()] > 0).sorted(Comparator.comparingDouble((Line line) -> -scores[line.order()])
                .thenComparingInt(Line::order)).limit(TOLD).map(Line::text).map(text -> text.length() > LONGEST_LINE ? text.substring(0, LONGEST_LINE) + "…" : text).toList();
    }

    /**
     * The options that hold a word of the request as it is — "DNS", "IPv6" —, each with its list:
     * {@code combobox "Type" css=#type has the option "DNS"}.
     */
    static List<String> options(String request, String elements, Browser browser, UnaryOperator<String> scrub) {
        List<String> asked = named(request);
        List<String> found = new ArrayList<>();
        int lists = 0;
        for (PageElement list : PageElement.read(elements)) {
            if (!list.role().equals("combobox") || ++lists > LISTS) continue;
            Target target = list.css() != null ? Target.of(Target.Kind.CSS, list.css())
                    : list.name().isBlank() ? null : Target.role(list.role(), list.name());
            if (target == null) continue;
            try {
                for (String read : browser.limits(target).options()) {
                    String option = scrub.apply(read);
                    if (found.size() < TOLD && named(option).stream().anyMatch(asked::contains)) found.add(list.line() + " has the option \"" + option.strip() + "\"");
                }
            } catch (BrowserException unreadable) {
                // a list that is gone, or a browser that cannot read one: nothing to tell of it
            }
        }
        return found;
    }

    /**
     * Whether what the step acts on is called by a word of the request, whatever that word: "modifier" names no element
     * where words are compared, since most requests have such a verb, and is the name of the link to press all the same.
     */
    static boolean hasAsWritten(BrowserStep step, String request, String elements) {
        if (step.target() == null || step.target().text() == null) return false;
        String name = step.target().kind() == Target.Kind.CSS ? PageElement.called(step.target().text(), elements) : step.target().text();
        List<String> asked = written(request);
        return written(name).stream().anyMatch(asked::contains);
    }

    private static List<String> written(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}", "").toLowerCase(Locale.ROOT);
        return WORD.matcher(plain).results().map(MatchResult::group).filter(word -> word.length() > 3 && !NOT_TOLD.contains(word)).toList();
    }

    private static List<String> named(String text) {
        return WORD.matcher(text).results().map(word -> word.group().toLowerCase(Locale.ROOT))
                .filter(word -> !NOT_TOLD.contains(word) && word.chars().anyMatch(Character::isLetter) && (word.chars().anyMatch(Character::isDigit) || !StepWords.words(word).isEmpty()))
                .toList();
    }

    /**
     * The element a click or a fill acts on, as the chat says it, when it has none of the words asked (a fill's value
     * and {@link #ACTING} aside): "textbox "Product"" for "log out". A small model at times acts on whatever the page
     * offers; the chat says so beside the step, which is kept, since a word in another language would refuse a right
     * step. Empty when it has some of the words, or the request has none to compare.
     */
    static String unnamed(BrowserStep step, String asked, String elements) {
        if (step.action() != StepAction.CLICK && step.action() != StepAction.FILL || step.target() == null) return "";
        List<String> value = step.value() == null ? List.of() : StepWords.words(step.value());
        List<String> words = StepWords.words(asked).stream().filter(word -> !value.contains(word) && !ACTING.contains(word)).toList();
        if (words.isEmpty()) return "";
        Target target = step.target();
        String name = target.text() == null ? "" : target.text();
        String shown = target.describe();
        if (target.kind() == Target.Kind.CSS) {
            String named = PageElement.called(name, elements);
            if (!named.isEmpty()) shown += " (" + named + ")";
            name = name.replaceAll("[^\\p{L}]+", " ") + " " + named;
        }
        return StepWords.shares(words, StepWords.words(name)) ? "" : shown;
    }
}
