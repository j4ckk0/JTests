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
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * A sentence's steps named by their words named by their numbers instead, with no model: "remove the payment step" is
 * "remove step 7". The chat then reads the sentence itself when it is one of its own forms, else the model is told the
 * numbers ({@code TestBuilder.translate}). A step is named only by words that name it alone ({@link StepWords}); what
 * follows a colon is never read.
 */
public final class StepNumbering {

    private StepNumbering() {
    }

    /** A word that may stand in a step's name: never one that joins or places it. */
    private static final String NAME_WORD = "(?!(?:before|after|and|or|of|to|the|with|then|instead|first|last)(?![\\p{L}'’-]))[\\p{L}'’-]+";
    /**
     * What a sentence says of a step once it has named it — "l'étape du paiement doit …", "the borrow step should …" —:
     * never part of its name, or the rest of the sentence would be taken with it.
     */
    private static final String VERB_AFTER = "should|must|can|could|has|have|is|are|does|needs?|doit|doivent|devrait|devraient|pourrait|peut|est|sont"
            + "|ne|fait|sert|v[ée]rifie|plut[oô]t";
    /** The words that name the login, step 2 when the test has one — never "Log out", whose words look like it. */
    private static final Pattern LOGIN = Pattern.compile("(?U)\\s*(?:the\\s+|la\\s+|l['’]\\s?)?(?:log\\s*-?\\s*in|login|sign\\s*-?\\s*in|logging\\s+in"
            + "|connexion|identification|authentification)\\s*");
    /** Step 1 named by what it does — "the step that opens the site", "l'ouverture du site" —: the site's address, refused. */
    private static final Pattern OPENING = Pattern.compile("(?U)(?<!\\p{L})(?:the\\s+step\\s+(?:that|which)\\s+opens\\s+the\\s+(?:site|website|home\\s*page)"
            + "|the\\s+site's\\s+opening(?:\\s+step)?|the\\s+opening\\s+(?:of\\s+the\\s+(?:site|website)|step)|(l['’]\\s?ouverture\\s+du\\s+site"
            + "|l['’]\\s?[ée]tape\\s+(?:d['’]\\s?ouverture(?:\\s+du\\s+site)?|qui\\s+ouvre\\s+le\\s+site)))(?!\\p{L})");
    /** The login named alone as what an edit takes — "remove the login", "déplace la connexion" —, not "after the login". */
    private static final Pattern LOGIN_TAKEN = Pattern.compile("(?U)^(?:remove|delete|drop|erase|cut|move|put|rename|change|skip"
            + "|supprim\\p{L}*|enl[eè]v\\p{L}*|retir\\p{L}*|effac\\p{L}*|d[ée]plac\\p{L}*|renomm\\p{L}*|modifi\\p{L}*|chang\\p{L}*|vir\\p{L}*)\\s+"
            + "(the\\s+(?:log\\s*-?\\s*in|login|sign\\s*-?\\s*in)|(la\\s+connexion|l['’]\\s?identification))(?=\\s*[.!]?$|\\s+(?:before|after|to|avant|apr[eè]s|[àa]|au|en)(?!\\p{L})|\\s*:)");

    /** Where the words of "the step that…" or "l'étape du…" end: a word that places, joins, goes on or repeats, or a mark. */
    private static final String NAME_END = "(?=\\s+(?:before|after|and|to|with|avec|then|instead|first|last|avant|apr[eè]s|et|au|à|en|puis|par|" + VERB_AFTER + ")(?![\\p{L}])"
            + "|\\s+(?:twice|again|once\\s+more|(?:deux|trois)\\s+fois|encore|de\\s+nouveau|[àa]\\s+nouveau)(?![\\p{L}])"
            // what is added to it begins: "ajoute à l'étape du montant une vérif que …", "… un clic sur OK"
            + "|\\s+(?:une\\s+(?:v[ée]rif\\w*|[ée]tape|action)|un\\s+(?:contr[ôo]le|clic|appui))(?![\\p{L}])"
            + "|\\s+n['’]|\\s*[,.;:!?]|\\s*$)";
    /** "the payment step", "the sent folder step": one to three words before "step" — never "steps", several. */
    private static final Pattern THE_X_STEP = Pattern.compile("(?U)(?<!\\p{L})the\\s+((?:" + NAME_WORD + "\\s+){1,3})step(?![\\p{L}])");
    /** "the step that opens the cart", "the step which saves the date". */
    private static final Pattern THE_STEP_THAT = Pattern.compile("(?U)(?<!\\p{L})the\\s+step\\s+(?:that|which)\\s+(.+?)" + NAME_END);
    /** "l'étape du paiement", "l'étape qui emprunte" — never "les étapes". */
    private static final Pattern L_ETAPE = Pattern.compile("(?U)(?<!\\p{L})l['’]\\s?[ée]tape\\s+(?:du|de\\s+la|de\\s+l['’]|des|de|d['’]|qui)\\s*(.+?)" + NAME_END);

    /** Where the words of several steps end: as a step's name does, but a name joined by "and" goes on. */
    private static final String NAMES_END = "(?=\\s+(?:before|after|to|with|avec|then|instead|first|last|avant|apr[eè]s|au|à|en|puis|par|" + VERB_AFTER + ")(?![\\p{L}])"
            + "|\\s+(?:twice|again|once\\s+more|(?:deux|trois)\\s+fois|encore|de\\s+nouveau|[àa]\\s+nouveau)(?![\\p{L}])"
            + "|\\s+n['’]|\\s*[,.;:!?]|\\s*$)";
    /** "the steps about the cart", "the steps of the checkout and the payment". */
    private static final Pattern THE_STEPS_ABOUT = Pattern.compile("(?U)(?<!\\p{L})the\\s+steps\\s+(?:about|of|for|with|that|which|on)\\s+(.+?)" + NAMES_END);
    /** "the cart steps", "the checkout and payment steps". */
    private static final Pattern THE_X_STEPS = Pattern.compile("(?U)(?<!\\p{L})the\\s+((?:" + NAME_WORD + "\\s+|and\\s+){1,4})steps(?![\\p{L}])");
    /** "les étapes du panier", "les étapes qui tapent et enregistrent la date". */
    private static final Pattern LES_ETAPES = Pattern.compile("(?U)(?<!\\p{L})les\\s+[ée]tapes\\s+(?:du|de\\s+la|de\\s+l['’]|des|de|d['’]|qui|sur)\\s*(.+?)" + NAMES_END);

    /** The step a place names, not as "the … step": what follows "before", "after" or "once", to the clause's end. */
    private static final Pattern PLACE_TARGET = Pattern.compile("(?U)(?<!\\p{L})(before|after|avant|apr[eè]s|once|une\\s+fois(?:\\s+que)?|d[eè]s\\s+que)\\s+"
            + "(?!(?:the\\s+)?(?:steps?|every|each|all)(?![\\p{L}])|l['’]\\s?[ée]tapes?|les\\s+[ée]tapes|chaque|toutes?(?![\\p{L}])|\\d)(.+?)" + NAME_END);
    /**
     * A check no longer wanted, the whole sentence, and what names it: "no need to check the loan anymore", "ne vérifie
     * plus la page du livre".
     */
    private static final Pattern NO_CHECK = Pattern.compile("(?U)(?:please\\s+)?(?:no\\s+need\\s+to\\s+check|stop\\s+checking|no\\s+longer\\s+check"
            + "|(?:plus|pas)\\s+besoin\\s+de\\s+v[ée]rifier"
            + "|(?:don't|dont|do\\s+not)\\s+check|ne\\s+v[ée]rifie[sz]?\\s+(?:plus|pas)|ne\\s+(?:plus|pas)\\s+v[ée]rifier|arr[eê]te[sz]?\\s+de\\s+v[ée]rifier)"
            + "\\s+(?:that\\s+|whether\\s+|que\\s+|qu'|si\\s+)?(.+?)(?:\\s+any\\s?more|\\s+anymore)?\\s*[.!]?");

    /**
     * The sentence with each step it names by its words ("the payment step", "after the borrowing") named by its
     * number instead, when those words name one step alone. Steps named together ("the steps about the cart") are every
     * step that has the words; a check no longer wanted becomes "drop the check of step 9". What follows a colon is
     * kept as it is. Empty when it names no step so: the sentence is then read as it was said.
     */
    static String numbered(String sentence, List<PlanStep> steps, int first) {
        return numbering(sentence, steps, first).text();
    }

    /** A sentence {@link #numbered}, and whether some step it names by words was left unnumbered: no step has them alone. */
    public record Numbering(String text, boolean partial) {}

    public static Numbering numbering(String said, List<PlanStep> steps, int first) {
        // a step named by its place, "the second step", is the list's: numbered as such
        String sentence = SpokenNumbers.ordinalsInFigures(said);
        boolean byPlace = !sentence.equals(said);
        // a check no longer wanted, named by its step's words or its own: the chat's form for dropping it
        Matcher noCheck = NO_CHECK.matcher(sentence.strip().toLowerCase(Locale.ROOT).replace('’', '\''));
        if (!byPlace && noCheck.matches()) {
            int named = StepWords.namedBest(noCheck.group(1), steps);
            return new Numbering(named < 0 ? "" : "drop the check of step " + (first + named), false);
        }
        int colon = sentence.indexOf(':');
        String head = colon < 0 ? sentence : sentence.substring(0, colon), tail = colon < 0 ? "" : sentence.substring(colon);
        String lower = head.toLowerCase(Locale.ROOT);
        if (lower.length() != head.length()) return new Numbering("", false);
        boolean partial = false;
        // the spans named, each with its replacement, found by every pattern, then put in the sentence's order
        List<int[]> spans = new ArrayList<>();
        List<String> names = new ArrayList<>();
        // the site's opening and the login, steps the chat refuses to change, named by what they do
        Matcher opening = OPENING.matcher(lower);
        while (opening.find()) {
            spans.add(new int[] {opening.start(), opening.end()});
            names.add(opening.group(1) != null ? "l'étape 1" : "step 1");
        }
        Matcher login = LOGIN_TAKEN.matcher(lower);
        if (first > TestPlan.LOGIN_STEP && login.find()) {
            int start = login.start(login.group(1) != null ? 1 : 2), end = login.end(login.group(1) != null ? 1 : 2);
            if (spans.stream().noneMatch(span -> start < span[1] && span[0] < end)) {
                spans.add(new int[] {start, end});
                names.add((login.group(2) != null ? "l'étape " : "step ") + TestPlan.LOGIN_STEP);
            }
        }
        for (Pattern pattern : List.of(THE_STEP_THAT, THE_X_STEP, L_ETAPE)) {
            Matcher found = pattern.matcher(lower);
            while (found.find()) {
                int start = found.start(), end = pattern == THE_X_STEP ? found.end() : found.end(1);
                if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
                String words = found.group(1);
                if (StepWords.BY_PLACE.matcher(words).find()) continue;
                if (LOGIN.matcher(words).matches()) {
                    // the login, a fixed step the chat refuses to change: named so, when the test has one
                    if (first <= TestPlan.LOGIN_STEP) continue;
                    spans.add(new int[] {start, end});
                    names.add((pattern == L_ETAPE ? "l'étape " : "step ") + TestPlan.LOGIN_STEP);
                    continue;
                }
                int named = StepWords.namedBest(words, steps);
                if (named < 0) {
                    partial |= !StepWords.words(words).isEmpty();
                    continue;
                }
                // "l'étape d'arrivée confirme que le champ contient …": only the words that already name the step are
                // its name, what follows them is kept
                int nameEnd = pattern == THE_X_STEP ? end : found.start(1) + shortestName(words, named, steps);
                spans.add(new int[] {start, nameEnd});
                names.add((pattern == L_ETAPE ? "l'étape " : "step ") + (first + named));
            }
        }
        // several steps named by their words: every step that has them, each name joined by "and" finding one
        for (Pattern pattern : List.of(THE_STEPS_ABOUT, THE_X_STEPS, LES_ETAPES)) {
            Matcher found = pattern.matcher(lower);
            while (found.find()) {
                int start = found.start(), end = pattern == THE_X_STEPS ? found.end() : found.end(1);
                if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
                String words = found.group(1);
                if (StepWords.BY_PLACE.matcher(words).find() || StepWords.words(words).isEmpty()) continue;
                List<Integer> named = namedAll(words, steps);
                if (named.isEmpty()) {
                    partial = true;
                    continue;
                }
                List<Integer> numbers = named.stream().map(index -> first + index).toList();
                spans.add(new int[] {start, end});
                names.add(pattern == LES_ETAPES ? enFrancais(numbers) : ChatCommand.described(numbers));
            }
        }
        // the step a place names without the word "step": "after the borrowing", "avant la date d'arrivée"
        Matcher place = PLACE_TARGET.matcher(lower);
        while (place.find()) {
            int start = place.start(2), end = place.end(2);
            if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
            if (StepWords.BY_PLACE.matcher(place.group(2)).find()) continue;
            if (LOGIN.matcher(place.group(2)).matches()) {
                if (first <= TestPlan.LOGIN_STEP) continue;
                spans.add(new int[] {start, end});
                names.add((place.group(1).startsWith("a") && !place.group(1).equals("after") ? "l'étape " : "step ") + TestPlan.LOGIN_STEP);
                continue;
            }
            int named = StepWords.namedBest(place.group(2), steps);
            if (named < 0) {
                partial |= !StepWords.words(place.group(2)).isEmpty();
                continue;
            }
            // "once the reference is typed", "une fois le montant saisi": after that step, said so
            boolean once = !place.group(1).matches("before|after|avant|apr[eè]s");
            // "once the reference is typed, …": the whole clause, to its comma, said as "after step 7"
            int clauseEnd = once ? lower.substring(end).replaceFirst("[,;.!?].*$", "").length() + end : end;
            spans.add(new int[] {once ? place.start(1) : start, clauseEnd});
            String french = once ? "après l'étape " : "l'étape ", english = once ? "after step " : "step ";
            boolean inFrench = once ? !place.group(1).equals("once") : place.group(1).startsWith("a") && !place.group(1).equals("after");
            names.add((inFrench ? french : english) + (first + named));
        }
        // the steps named by their place from the end: "the last two steps", "l'avant-dernière étape"
        Matcher fromTheEnd = NAMED_FROM_THE_END.matcher(lower);
        int last = first + steps.size() - 1;
        while (fromTheEnd.find() && !steps.isEmpty()) {
            int start = fromTheEnd.start(), end = fromTheEnd.end();
            if (spans.stream().anyMatch(span -> start < span[1] && span[0] < end)) continue;
            String many = fromTheEnd.group(1) != null ? fromTheEnd.group(1) : fromTheEnd.group(2) != null ? fromTheEnd.group(2) : fromTheEnd.group(3);
            boolean french = fromTheEnd.group(3) != null || fromTheEnd.group().contains("avant");
            List<Integer> numbers = new ArrayList<>();
            int count = many == null ? 0 : List.of("2", "two", "deux").contains(many) ? 2 : 3;
            for (int number = count == 0 ? last - 1 : last - count + 1; number <= (count == 0 ? last - 1 : last); number++) numbers.add(number);
            if (numbers.getFirst() < first) continue;
            spans.add(new int[] {start, end});
            names.add(french ? enFrancais(numbers) : ChatCommand.described(numbers));
        }
        if (spans.isEmpty()) return new Numbering(byPlace ? sentence : "", false);
        StringBuilder out = new StringBuilder(head);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < spans.size(); i++) order.add(i);
        order.sort((a, b) -> spans.get(b)[0] - spans.get(a)[0]);
        for (int i : order) out.replace(spans.get(i)[0], spans.get(i)[1], names.get(i));
        return new Numbering(out.append(tail).toString(), partial);
    }

    /**
     * The change of the steps the chat reads by itself in a sentence {@link #numbered} rewrote: "remove step 7" from
     * "remove the payment step". Empty when it is not one of the chat's own forms, which the model then reads.
     */
    public static Optional<ChatCommand> readNumbered(String numbered) {
        if (numbered.isEmpty()) return Optional.empty();
        ChatCommand read = ChatCommand.read(numbered);
        boolean edit = read instanceof ChatCommand.Remove || read instanceof ChatCommand.RemoveLast || read instanceof ChatCommand.RemoveAfter
                || read instanceof ChatCommand.Move || read instanceof ChatCommand.MoveToEdge || read instanceof ChatCommand.Swap
                || read instanceof ChatCommand.Insert || read instanceof ChatCommand.Expect || read instanceof ChatCommand.DropCheck
                || read instanceof ChatCommand.Duplicate || read instanceof ChatCommand.Rename || read instanceof ChatCommand.Change;
        return edit ? Optional.of(read) : Optional.empty();
    }

    /**
     * A doubt when the steps an edit reads leave out one that the sentence names by its words beside another, "the
     * departure and the arrival should each check …" read as step 3 alone: each name the words of one step only. None
     * when the sentence has a number, which {@link #leftOut} weighs.
     */
    public static Said leftOutByWords(String sentence, List<PlanStep> steps, int first, Collection<Integer> read) {
        if (read.isEmpty()) return Said.NOTHING;
        int colon = sentence.indexOf(':');
        String before = colon < 0 ? sentence : sentence.substring(0, colon);
        if (before.matches("(?s).*\\d.*")) return Said.NOTHING;
        String[] names = before.split("(?iU)\\s+(?:and|et)\\s+");
        if (names.length < 2) return Said.NOTHING;
        TreeSet<Integer> named = new TreeSet<>();
        // a name that fits two steps ("the tickets") is passed over: the other names still say which steps are meant
        int unclear = 0;
        for (String name : names) {
            int best = StepWords.namedBest(name, steps);
            if (best < 0) unclear++;
            else named.add(first + best);
        }
        if (named.isEmpty() || named.size() + unclear < 2) return Said.NOTHING;
        List<Integer> missing = named.stream().filter(number -> !read.contains(number)).toList();
        return missing.isEmpty() ? Said.NOTHING : Said.count("numbers.leftOut", missing.size(), ChatCommand.numbers(missing));
    }

    /** "the first step", "la première étape", "l'étape 1re": step 1, as the list numbers it; never a page's, "go to the first step". */
    private static final Pattern FIRST_STEP = Pattern.compile("(?U)(?<!(?:^|\\s)(?:to|at|on|from|[àa]|vers|sur)\\s(?:the\\s|la\\s)?)(?<!\\p{L})"
            + "(?:first\\s+step|premi[eè]re\\s+[ée]tape|first\\s+(?:and|&)\\s+(?:the\\s+)?last\\s+(?:steps?|ones?)|premi[eè]re\\s+et\\s+(?:la\\s+)?derni[eè]re"
            + "(?:\\s+[ée]tapes?)?)(?!s|\\p{L})");
    /** "the last step", "la dernière étape": the test's last, whatever its words. */
    private static final Pattern LAST_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:(?:the\\s+)?(?:last|final)\\s+step|(?:la\\s+)?derni[eè]re\\s+[ée]tape|l'[ée]tape\\s+finale)(?!\\p{L})");

    /**
     * The answer to a question about a step named by its words (ChatReader.ABOUT_A_STEP): what it does when the words
     * name one step, else the steps shown; empty for any other sentence.
     */
    public static Optional<ChatCommand> question(String sentence, List<PlanStep> steps, int first) {
        // read as ChatCommand reads it: "ok so", "please" and the question mark around it taken off
        String lower = ChatReader.polite(sentence).toLowerCase(Locale.ROOT).replace('’', '\'');
        if (!ChatReader.ABOUT_A_STEP.matcher(lower).matches()) return Optional.empty();
        // "explain the last step", "explique-moi la dernière étape"
        if (LAST_STEP.matcher(lower).find() && !steps.isEmpty()) return Optional.of(new ChatCommand.Explain(first + steps.size() - 1));
        String numbered = numbering(sentence, steps, first).text();
        return Optional.of(numbered.isEmpty() || !(ChatCommand.read(numbered) instanceof ChatCommand.Explain explain) ? new ChatCommand.ShowSteps()
                : explain);
    }

    /**
     * The length of the shortest start of {@code words}, word by word, that names the same step as all of them, the
     * {@code named}th: "arrivée" of "arrivée confirme que le champ contient Paris", "montant" of "montant une vérif que …".
     */
    private static int shortestName(String words, int named, List<PlanStep> steps) {
        // only before a clause of its own: "… du virement" stays the name's, "… confirme que …" is what is asked
        if (!A_CLAUSE.matcher(words).find()) return words.length();
        Matcher word = Pattern.compile("(?U)\\S+").matcher(words);
        while (word.find()) {
            if (word.end() < words.length() && StepWords.namedBest(words.substring(0, word.end()), steps) == named) return word.end();
        }
        return words.length();
    }

    /** A clause that says what is asked, not a step's name: "… que le champ contient …", "… that the total shows …". */
    private static final Pattern A_CLAUSE = Pattern.compile("(?U)(?<!\\p{L})(?:que|qu['’]|that|whether)(?!\\p{L})");

    /**
     * The indexes of every step that has a word of each name these words join by "and": "the checkout and the payment"
     * finds the checkout's steps and the payment's; empty when a name finds none, which is no reading of them.
     */
    private static List<Integer> namedAll(String text, List<PlanStep> steps) {
        TreeSet<Integer> all = new TreeSet<>();
        for (String name : text.split("(?U)\\s+(?:and|et)\\s+")) {
            List<List<String>> asked = StepWords.wordsEach(name);
            if (asked.isEmpty()) continue;
            List<Integer> found = new ArrayList<>();
            for (int i = 0; i < steps.size(); i++) {
                List<String> stepWords = StepWords.words(StepWords.text(steps.get(i)));
                if (asked.stream().anyMatch(one -> StepWords.shares(one, stepWords))) found.add(i);
            }
            if (found.isEmpty()) return List.of();
            all.addAll(found);
        }
        return List.copyOf(all);
    }

    /** "les étapes 3, 4 et 5", "l'étape 4", as the chat reads them. */
    private static String enFrancais(List<Integer> numbers) {
        if (numbers.size() == 1) return "l'étape " + numbers.getFirst();
        List<String> each = numbers.stream().map(String::valueOf).toList();
        return "les étapes " + String.join(", ", each.subList(0, each.size() - 1)) + " et " + each.getLast();
    }

    /**
     * Steps named by their place from the end, as numbering writes them in figures: "the last two steps", "the last two"
     * at the sentence's end, "les deux dernières étapes", "the one before last", "l'avant-dernière étape"; never "a step
     * before the last", which is somewhere to put one.
     */
    private static final Pattern NAMED_FROM_THE_END = Pattern.compile("(?U)(?<!\\p{L})(?:(?:the\\s+)?(?:last|final)\\s+(two|three|2|3)(?:\\s+(?:steps|ones)|(?=\\s*[.!?]*$))"
            + "|(?:the\\s+)?(two|three|2|3)\\s+last\\s+(?:steps|ones)"
            + "|(?:les\\s+)?(deux|trois|2|3)\\s+derni[eè]res(?:\\s+[ée]tapes|(?=\\s*[.!?]*$))"
            + "|the\\s+(?:one|step)\\s+before\\s+(?:the\\s+)?last(?:\\s+(?:one|step))?|(?:the\\s+)?(?:second[\\s-]+to[\\s-]+last|penultimate)(?:\\s+(?:one|step))?"
            + "|(?:l'|la\\s+)avant-derni[eè]re(?:\\s+[ée]tape)?)(?!\\p{L})");

    /**
     * Steps named by their place from the end: "the last two steps", "les deux dernières", "the one before last",
     * "l'avant-dernière"; group 1, 2 or 3 the count of the last steps, none for the one before the last.
     */
    private static final Pattern FROM_THE_END = Pattern.compile("(?U)(?<!\\p{L})(?:(?:the\\s+)?(?:last|final)\\s+(two|three|2|3)(?!\\p{L})|(?:the\\s+)?(two|three|2|3)\\s+last"
            + "|(?:les\\s+)?(deux|trois|2|3)\\s+derni[eè]res|(?:the\\s+)?(?:one|step)\\s+before\\s+(?:the\\s+)?last|second\\s+to\\s+last|penultimate"
            + "|(?:l')?avant-derni[eè]re)(?!\\p{L})");

    /**
     * A doubt when a sentence names steps by their place from the end — "lose the last two steps" — and the edit read
     * is not of those: a small model counts from the end badly. A removal, a swap, a copy or a check dropped is read of
     * those steps alone; any other edit at least of them.
     */
    public static Said fromTheEnd(String sentence, int count, int first, ChatCommand read, Collection<Integer> stepsRead) {
        if (count == 0 || stepsRead.isEmpty()) return Said.NOTHING;
        int colon = sentence.indexOf(':');
        String lower = (colon < 0 ? sentence : sentence.substring(0, colon)).toLowerCase(Locale.ROOT).replace('’', '\'');
        Matcher place = FROM_THE_END.matcher(lower);
        if (!place.find()) return Said.NOTHING;
        String quoted = sentence.substring(place.start(), place.end()).strip();
        String said = place.group(1) != null ? place.group(1) : place.group(2) != null ? place.group(2) : place.group(3);
        int last = first + count - 1;
        List<Integer> named = new ArrayList<>();
        if (said == null) {
            named.add(last - 1);
        } else {
            int many = List.of("2", "two", "deux").contains(said) ? 2 : 3;
            for (int number = last - many + 1; number <= last; number++) named.add(number);
        }
        if (named.getFirst() < first) return Said.NOTHING;
        boolean alone = read instanceof ChatCommand.Remove || read instanceof ChatCommand.RemoveLast || read instanceof ChatCommand.Swap
                || read instanceof ChatCommand.Duplicate || read instanceof ChatCommand.DropCheck;
        boolean same = alone && !place.find() ? new TreeSet<>(stepsRead).equals(new TreeSet<>(named)) : stepsRead.containsAll(named);
        if (same) return Said.NOTHING;
        return Said.count("numbers.fromTheEnd", named.size(), quoted, ChatCommand.numbers(named));
    }

    /**
     * A doubt when the steps an edit reads leave out a step the sentence names by its number — "l'étape 1 à la fin" read
     * as step 7 moved —: none when it names none, or the edit reads none.
     */
    public static Said leftOut(String sentence, Collection<Integer> read) {
        if (read.isEmpty()) return Said.NOTHING;
        List<Integer> named = new ArrayList<>(ChatReader.stepsNamed(sentence));
        // "the first step" is the list's, step 1, as "the second step" is step 2: left to the model, said back with a doubt
        int colon = sentence.indexOf(':');
        String before = (colon < 0 ? sentence : sentence.substring(0, colon)).toLowerCase(Locale.ROOT).replace('’', '\'');
        if (FIRST_STEP.matcher(before).find() && !named.contains(1)) named.addFirst(1);
        List<Integer> missing = named.stream().filter(number -> !read.contains(number)).toList();
        return missing.isEmpty() ? Said.NOTHING : Said.count("numbers.leftOut", missing.size(), ChatCommand.numbers(missing));
    }
}
