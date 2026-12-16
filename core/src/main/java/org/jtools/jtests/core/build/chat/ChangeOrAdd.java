package org.jtools.jtests.core.build.chat;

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
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.plan.PlanStep;

/**
 * Whether a sentence read as steps to add may be a change of the test's steps instead ("look for Foundation instead of
 * Dune"), and the user's answer when the chat asks which.
 */
public final class ChangeOrAdd {

    /** A verb that moves something — not "move to the top of the page" —, then where to: the start, the end. */
    private static final Pattern TO_AN_EDGE = Pattern.compile("(?U)^(?:move|put|mets|mettre|d[ée]plac\\w*)\\s+"
            + "(?!(?:to|on|onto|into|in|at|through|down|up|back|vers|dans|sur|en)(?!\\p{L}))[^\\n]*?(?<!\\p{L})(?:(?:to|at)\\s+the\\s+(?:end|start|beginning|top|bottom)"
            + "|[àa]\\s+la\\s+fin|au\\s+d[ée]but|en\\s+premier|en\\s+dernier)(?!\\p{L})");
    /** What a sentence would replace: the words after "instead of", to the end of the clause. */
    private static final Pattern INSTEAD = Pattern.compile("(?U)(?<!\\p{L})(?:instead\\s+of|rather\\s+than|au\\s+lieu\\s+(?:de|du|des|d')"
            + "|[àa]\\s+la\\s+place\\s+de)\\s+([^,.;:\\n]+)");
    /** "don't check the sent folder": a check dropped, or a box left unticked — what it names, to the clause's end. */
    private static final Pattern DONT_CHECK = Pattern.compile("(?U)^(?:don't|dont|do\\s+not)\\s+check\\s+"
            + "(?!that(?!\\p{L})|whether(?!\\p{L}))([^,.;:\\n]+)");
    /** "first of all, …", "tout d'abord, …": the test's start, or a way of speaking — never a bare "first", "d'abord", too common. */
    private static final Pattern FIRST_OF_ALL = Pattern.compile("(?U)^(?:first\\s+of\\s+all|first\\s+thing|before\\s+anything(?:\\s+else)?"
            + "|tout\\s+d'abord|avant\\s+tout)(?!\\p{L})");
    /** Something put before or after something else — "put the search before the login" —: what, and next to what. */
    private static final Pattern NEXT_TO = Pattern.compile("(?U)^(?:move|put|place|mets|mettre|mettez|d[ée]plac\\w*|plac\\w*)\\s+"
            + "(?!(?:to|on|onto|into|in|at|through|down|up|back|vers|dans|sur|en)(?!\\p{L}))((?:(?!(?<!\\p{L})(?:in|into|on|onto|to|dans|sur|au|aux|[àa])(?!\\p{L}))[^\\n,;:])+?)\\s+(?:right\\s+|just\\s+|juste\\s+)?"
            + "(?:before|after|avant|apr[eè]s)\\s+([^,.;:!?\\n]+)");
    /** Something done again — "do the search twice", "fais la recherche deux fois" —: what. */
    private static final Pattern AGAIN = Pattern.compile("(?U)^(?:do|redo|fais|faites|faire|refais|refaites|refaire)\\s+"
            + "([^\\n,;:]+?)\\s+(?:again|twice|two\\s+times|once\\s+more|deux\\s+fois|encore(?:\\s+une\\s+fois)?|une\\s+(?:deuxi[eè]me|seconde|autre)\\s+fois)[.!?]*$");
    /** What a sentence would be done after: "after opening my loans, …", to the comma — never the login, step 2. */
    private static final Pattern AFTER_DOING = Pattern.compile("(?U)^(?:after|before|apr[eè]s|avant)\\s+"
            + "(?!(?:logging|signing)\\s+(?:in|on)(?!\\p{L})|s'[eê]tre\\s+connect|(?:d')?avoir\\s+connect)(\\p{L}+ing(?!\\p{L})[^,.;:\\n]*"
            + "|(?:avoir|d'avoir)\\s+[^,.;:\\n]+)");
    private static final Pattern CHANGE = Pattern.compile("(?U)(?:change|a\\s+change|change\\s+(?:it|them|the\\s+steps)"
            + "|edit|modify|changer|modifier|modifie|une\\s+modification)\\s*[.!]*");
    private static final Pattern ADD = Pattern.compile("(?U)(?:add|add\\s+(?:it|them|steps|new\\s+steps)|new\\s+steps?"
            + "|ajouter|ajoute|ajoute-les|de\\s+nouvelles\\s+[ée]tapes|nouvelles?\\s+[ée]tapes?)\\s*[.!]*");

    /**
     * Whether a sentence read as steps to add may be a change of the steps it has: something moved to the start or
     * the end; or, naming a step of the test by its words, something put before or after it, done again, put
     * "instead of" it, its check not wanted, or done after it ("put the search before the login"). Never on a test
     * with no step of its own yet, nor for several steps asked at once.
     */
    public static boolean mayBeAChange(String sentence, List<PlanStep> steps) {
        if (steps.isEmpty() || ChatReader.stepsAsked(sentence).size() > 1) return false;
        String lower = ChatReader.polite(sentence).toLowerCase(Locale.ROOT).replace('’', '\'');
        if (TO_AN_EDGE.matcher(lower).find() || FIRST_OF_ALL.matcher(lower).find()) return true;
        Matcher nextTo = NEXT_TO.matcher(lower);
        if (nextTo.find() && (StepWords.namesAStep(nextTo.group(1), steps, 1) || StepWords.namesAStep(nextTo.group(2), steps, 1))) return true;
        Matcher again = AGAIN.matcher(lower);
        if (again.find() && StepWords.namesAStep(again.group(1), steps, 1)) return true;
        Matcher instead = INSTEAD.matcher(lower);
        if (instead.find() && StepWords.namesAStep(instead.group(1), steps, 1)) return true;
        Matcher noCheck = DONT_CHECK.matcher(lower);
        if (noCheck.find() && StepWords.namesAStep(noCheck.group(1), steps, 2)) return true;
        Matcher after = AFTER_DOING.matcher(lower);
        return after.find() && StepWords.namesAStep(after.group(1), steps, 2);
    }

    /** True for a change, false for steps to add, null for any other answer. */
    public static Boolean answer(String message) {
        String lower = message.strip().toLowerCase(Locale.ROOT);
        if (CHANGE.matcher(lower).matches()) return true;
        if (ADD.matcher(lower).matches()) return false;
        return null;
    }

    private ChangeOrAdd() {}
}
