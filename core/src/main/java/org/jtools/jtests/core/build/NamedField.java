package org.jtools.jtests.core.build;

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
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * The field a request names when the model fills another: "set lea as the username", the form's first field, "Name",
 * filled. And the value a request gives, typed as the person wrote it.
 */
final class NamedField {

    /** A line of the page's elements that is a field a text goes in, and its name. */
    private static final Pattern FIELD = Pattern.compile("- (?:textbox|searchbox|spinbutton|combobox) \"(.*?)\"(?: css=.*| \\(of .*)?");

    private NamedField() {}

    /**
     * The one field of the page that has the most of the request's words, as the model reads it — {@code textbox
     * "Username"} —, when the field filled has none of them; empty when it has some, no field has any, or several have
     * as many: which one is meant is then the model's to say.
     */
    static String insteadOf(BrowserStep filled, String request, String elements) {
        if (filled.action() != StepAction.FILL || StepAsker.unnamed(filled, request, elements).isEmpty()) return "";
        // a value's own words name no field; {{username}} is no word of the person's
        List<String> value = filled.value() == null || BrowserStep.holdsAPlaceholder(filled.value()) ? List.of() : StepWords.words(filled.value());
        String named = "";
        long most = 0;
        for (String line : elements.split("\n")) {
            Matcher field = FIELD.matcher(line.strip());
            if (!field.matches()) continue;
            long shared = StepWords.shared(request, value, field.group(1));
            if (shared > most) named = line.strip().substring(2, line.strip().indexOf('"')) + "\"" + field.group(1) + "\"";
            else if (shared == most) named = "";
            most = Math.max(most, shared);
        }
        return named;
    }

    /**
     * The step, a fill's value in the capitals the person wrote it in when their request names the field: "set lea as
     * the username". In "order some tea", which names none, "Tea" is as good, and is what the model chose.
     */
    static BrowserStep inTheirCapitals(BrowserStep step, String words, String goal, String elements) {
        if (step.action() != StepAction.FILL || step.value() == null || step.target() == null || step.target().text() == null) return step;
        String field = step.target().kind() == Target.Kind.CSS ? StepAsker.nameOf(step.target().text(), elements) : step.target().text();
        if (StepWords.shared(words, StepWords.words(step.value()), field) == 0) return step;
        String value = asWritten(step.value(), goal);
        return value.equals(step.value()) ? step : new BrowserStep(step.action(), step.target(), value, step.caption());
    }

    /** A request to look for something, whose words are then what to type: "search the monitors for photo". */
    private static final Pattern SEARCH = Pattern.compile("(?iuU)\\b(?:search|find|look\\s+(?:for|up)|filter|(?:re)?cherche[rz]?|trouve[rz]?|filtre[rz]?)\\b");

    /**
     * The step, a search made of the person's own words when the model lengthened them into a name it read on the page:
     * "photo" typed as "Photo archive" finds less than what was asked. Only words the request has are kept, and only
     * when they follow each other in both.
     */
    static BrowserStep inTheirWords(BrowserStep step, String goal) {
        if (step.action() != StepAction.FILL || step.value() == null || BrowserStep.holdsAPlaceholder(step.value()) || !SEARCH.matcher(goal).find()) return step;
        String value = step.value().strip();
        if (value.isEmpty() || !asWritten(value, goal).equals(value) || goal.contains(value)) return step;
        List<String> words = List.of(value.split("\\s+"));
        for (int length = words.size() - 1; length > 0; length--) {
            for (int from = 0; from + length <= words.size(); from++) {
                String kept = String.join(" ", words.subList(from, from + length));
                String theirs = asWritten(kept, goal);
                boolean said = goal.contains(kept) ? Pattern.compile("(?U)(?<!\\w)" + Pattern.quote(kept) + "(?!\\w)").matcher(goal).find() : !theirs.equals(kept);
                if (said && !StepWords.words(kept).isEmpty()) return new BrowserStep(step.action(), step.target(), theirs, step.caption());
            }
        }
        return step;
    }

    /** The value in the capitals the person wrote it in: a model writes "Lea" for "lea", which a login refuses. */
    static String asWritten(String value, String request) {
        if (value == null || value.isBlank() || request.contains(value)) return value;
        Matcher written = Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(value.strip()) + "(?![\\p{L}\\p{N}])").matcher(request);
        return written.find() ? written.group() : value;
    }
}
