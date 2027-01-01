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

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.prompt.SameWords;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * A check, with no model, of the steps a model read in a sentence that names them by their words ("remove the payment
 * step"): a small model often takes the neighbouring step, so the chat says so before the user's yes. Silent when no
 * step has the sentence's words, or the sentence gives numbers or a place ("the first step"). Its reading of words
 * (English and French alike, {@link SameWords}) is {@link StepNumbering}'s too.
 */
public final class StepWords {

    /**
     * The words that name no step: the edits' verbs, the words for steps and places, in English and in French, written
     * without their accents.
     */
    private static final Set<String> NOT_NAMES = Set.of(
            "the", "and", "step", "steps", "that", "which", "this", "those", "these", "with", "after", "before", "then", "from",
            "into", "for", "its", "them", "one", "ones", "about", "instead", "should", "please", "also", "too", "where", "what",
            "remove", "delete", "drop", "get", "rid", "move", "put", "swap", "exchange", "rename", "call", "change", "insert", "add",
            "duplicate", "repeat", "copy", "check", "checks", "checking", "stop", "need", "anymore", "every", "all", "each",
            "first", "last", "second", "third", "next", "previous", "start", "end", "beginning", "twice", "right", "again",
            "two", "three", "four", "five", "deux", "trois", "quatre", "cinq",
            "etape", "etapes", "les", "des", "une", "qui", "que", "avec", "apres", "avant", "puis", "pour", "dans", "sur",
            "supprime", "supprimer", "enleve", "enlever", "retire", "retirer", "deplace", "deplacer", "mets", "mettre",
            "echange", "inverse", "renomme", "renommer", "appelle", "modifie", "modifier", "insere", "ajoute", "ajouter",
            "duplique", "repete", "copie", "verifie", "verifier", "verification", "plus", "premiere", "premier", "derniere",
            "dernier", "debut", "fin", "chaque", "toutes", "tous", "fois", "encore",
            // the other edit verbs the chat reads: never a step's name, even when a caption has them ("Place the order")
            "erase", "place", "switch", "make", "verify", "efface", "effacer", "vire", "virer", "placer", "permute", "permuter",
            "intervertis", "refais", "refaire", "verifs");

    /** A word, or a time a step chooses ("08:04"). */
    private static final Pattern WORD = Pattern.compile("\\p{L}+|\\d{1,2}[:h]\\d{2}");
    /** Logging in and out, each one word: "logs in" never names the step "Log out". */
    private static final Pattern LOG_IN = Pattern.compile("(?<!\\p{L})(?:log(?:s|ged|ging)?|sign(?:s|ed|ing)?)\\s+(?:in|on)(?!\\p{L})");
    private static final Pattern LOG_OUT = Pattern.compile("(?<!\\p{L})(?:log(?:s|ged|ging)?|sign(?:s|ed|ing)?)\\s+(?:out|off)(?!\\p{L})");
    /** One word in English, and no name: "nom d'utilisateur" is the field "Username", never the field "Name". */
    private static final Pattern USERNAME = Pattern.compile("(?<!\\p{L})(?:nom\\s+d['’]\\s*utilisateur|user\\s+name)(?!\\p{L})");
    /** A step named by its place, which the model reads from the list, not from the step's words. */
    static final Pattern BY_PLACE = Pattern.compile("(?U)(?<!\\p{L})(?:first|second|third|fourth|fifth|last|next|previous"
            + "|premi[eè]re?s?|deuxi[eè]mes?|seconde?s?|troisi[eè]mes?|quatri[eè]mes?|cinqui[eè]mes?|derni[eè]re?s?|suivante?s?|pr[ée]c[ée]dente?s?)"
            + "\\s+(?:\\d+\\s+|\\p{L}+\\s+)?(?:steps?|[ée]tapes?|one)(?!\\p{L})");
    /** Every step named at once — "remove all steps", "supprime toutes les étapes" —, by no words of its own. */
    private static final Pattern ALL_STEPS = Pattern.compile("(?U)(?<!\\p{L})(?:every|each|all(?:\\s+of)?(?:\\s+the)?|chaque|toutes\\s+les|tous\\s+les)"
            + "\\s+(?:steps?|[ée]tapes?)(?!\\p{L})");

    /** Words that ask for several steps at once: "remove everything to do with the list", "the two list steps". */
    private static final Pattern SEVERAL_SAID = Pattern.compile("(?U)(?<!\\p{L})(?:steps|[ée]tapes|everything|all|both|every|each|two|three"
            + "|those|these|them|things|and|or|tout|toutes|tous|deux|trois|ces|celles|ceux|et|ou)(?!\\p{L})|,");

    private StepWords() {
    }

    /**
     * Why the steps named may not be those the user meant: "Step 6 has none of your words, step 7 (Pay) has", or
     * "Step 6 (Go to the checkout) has none of your words"; empty when every step named has some of them, or when the
     * sentence's words name no step at all.
     *
     * @param sentence what the user wrote; what follows a colon is new words — a new name, what to do —, not a step's
     * @param steps    the test's own steps
     * @param first    the number of the first of them
     * @param named    the numbers of the steps the model read in it
     */
    public static Said doubt(String sentence, List<PlanStep> steps, int first, List<Integer> named) {
        if (named.isEmpty() || sentence.matches("(?s).*\\d.*") || BY_PLACE.matcher(sentence.toLowerCase(Locale.ROOT)).find()) return Said.NOTHING;
        int colon = sentence.indexOf(':');
        List<String> asked = words(colon < 0 ? sentence : sentence.substring(0, colon));
        if (asked.isEmpty()) return Said.NOTHING;
        List<Integer> without = new ArrayList<>();
        List<Integer> others = new ArrayList<>();
        boolean anyHas = false;
        for (int i = 0; i < steps.size(); i++) {
            int number = first + i;
            boolean has = shares(asked, words(text(steps.get(i))));
            anyHas |= has;
            if (named.contains(number) && !has) without.add(number);
            if (!named.contains(number) && has) others.add(number);
        }
        if (anyHas && without.isEmpty() && named.size() == 1 && named.getFirst() >= first && named.getFirst() < first + steps.size()) {
            // "the step where I pick the train" read as "Search the trains": another step has more of the words
            String words = colon < 0 ? sentence : sentence.substring(0, colon);
            int best = namedBest(words, steps);
            if (best >= 0 && first + best != named.getFirst() && shared(words, steps.get(best)) > shared(words, steps.get(named.getFirst() - first))) {
                return Said.of("words.fewerThan", named.getFirst(), first + best, captions(steps, first, List.of(first + best)));
            }
        }
        if (anyHas && without.isEmpty() && named.size() > 1 && !SEVERAL_SAID.matcher(sentence.toLowerCase(Locale.ROOT)).find()
                && named.stream().allMatch(number -> number >= first && number < first + steps.size())) {
            // "make clearing the list the very first thing" read as every step with "list": one has more of the words
            Said mostly = mostlyOne(colon < 0 ? sentence : sentence.substring(0, colon), steps, first, named);
            if (!mostly.isEmpty()) return mostly;
        }
        if (!anyHas || without.isEmpty()) return Said.NOTHING;
        if (others.isEmpty()) return Said.count("words.noneOfYours", without.size(), joined(without), captions(steps, first, without));
        String key = without.size() == 1 ? (others.size() == 1 ? "words.oneElseOne" : "words.oneElseMany")
                : (others.size() == 1 ? "words.manyElseOne" : "words.manyElseMany");
        return Said.of(key, joined(without), joined(others), captions(steps, first, others));
    }

    /**
     * Whether these words name a step of the test: one step has {@code atLeast} of them — or all of them, when there
     * are fewer —, "opening my loans" and "Open my loans".
     */
    public static boolean namesAStep(String text, List<PlanStep> steps, int atLeast) {
        List<List<String>> asked = wordsEach(text);
        if (asked.isEmpty()) return false;
        int needed = Math.min(atLeast, asked.size());
        return steps.stream().anyMatch(step -> {
            List<String> stepWords = words(text(step));
            return asked.stream().filter(one -> shares(one, stepWords)).count() >= needed;
        });
    }

    /** Something added: "add a check …", "ajoute une vérification …". */
    private static final Pattern ADDED = Pattern.compile("(?U)(?<!\\p{L})(?:add|insert|put\\s+in|ajoute[rz]?|ins[eè]re[rz]?|rajoute[rz]?)(?!\\p{L})");

    /** "before" or "after" a step, and the words that name it: "after the name step", "avant la date d'arrivée". */
    private static final Pattern PLACE = Pattern.compile("(?U)(?<!\\p{L})(before|after|avant|apr[eè]s)\\s+([^,.;:\\n]+)");

    /**
     * Why the place a model read may be the other side of the step the user named: "Your sentence says after step 7
     * (Type the guest's name), and I read before it", for a step inserted or moved. The step is the one the words after
     * "before" or "after" name best, alone; empty when the sentence says neither, both, or names no step alone.
     */
    public static Said placeDoubt(String sentence, List<PlanStep> steps, int first, ChatCommand read) {
        int colon = sentence.indexOf(':');
        String lower = (colon < 0 ? sentence : sentence.substring(0, colon)).toLowerCase(Locale.ROOT);
        Matcher place = PLACE.matcher(lower);
        if (!place.find()) return Said.NOTHING;
        boolean saidBefore = place.group(1).equals("before") || place.group(1).equals("avant");
        String words = place.group(2);
        if (place.find()) return Said.NOTHING;
        int named = namedBest(words, steps);
        if (named < 0) return Said.NOTHING;
        int number = first + named;
        boolean readBefore;
        switch (read) {
            // "add a check right after the seats are chosen: …" read as a check of that step: the sentence asks for a
            // step of its own after it
            case ChatCommand.Expect expect when !saidBefore && expect.number() == number && ADDED.matcher(lower).find() -> {
                return Said.of("words.checkAfterReadOn", number, captions(steps, first, List.of(number)));
            }
            case ChatCommand.Insert insert when insert.number() == number -> readBefore = insert.before();
            case ChatCommand.Insert insert when !saidBefore && insert.before() && insert.number() == number + 1 -> { return Said.NOTHING; }
            case ChatCommand.Insert insert when saidBefore && !insert.before() && insert.number() == number - 1 -> { return Said.NOTHING; }
            // "avant de vider la liste, ajoute une étape" read before step 6: the place is another step's
            case ChatCommand.Insert insert when insert.number() != ChatCommand.Insert.START && first <= insert.number() -> {
                return Said.of(saidBefore ? "words.saysBeforeReadOther" : "words.saysAfterReadOther", number, captions(steps, first, List.of(number)),
                        insert.number());
            }
            case ChatCommand.Move move when move.target() == number -> readBefore = move.before();
            // "put the date before the departure station" read before the arrival: the place is another step's
            case ChatCommand.Move move when !move.numbers().contains(number) && !(saidBefore && !move.before() && move.target() == number - 1)
                    && !(!saidBefore && move.before() && move.target() == number + 1) && first <= move.target() ->
            {
                return Said.of(saidBefore ? "words.saysBeforeReadOther" : "words.saysAfterReadOther", number, captions(steps, first, List.of(number)),
                        move.target());
            }
            default -> { return Said.NOTHING; }
        }
        if (readBefore == saidBefore) return Said.NOTHING;
        return Said.of(saidBefore ? "words.saysBeforeReadAfter" : "words.saysAfterReadBefore", number, captions(steps, first, List.of(number)));
    }

    /**
     * A doubt when a step read as added does what a step of the test does already, in the same words — "the servings
     * should come before opening the recipe" read as a new "set the servings to 6" —: a move, likely. Empty otherwise.
     */
    public static Said repeatsAStep(List<PlanStep> steps, int first, ChatCommand read) {
        if (!(read instanceof ChatCommand.Insert insert)) return Said.NOTHING;
        List<String> added = words(insert.request());
        if (added.isEmpty()) return Said.NOTHING;
        for (int i = 0; i < steps.size(); i++) {
            if (words(steps.get(i).action().caption()).equals(added)) {
                return Said.of("words.insertRepeats", first + i, captions(steps, first, List.of(first + i)));
            }
        }
        return Said.NOTHING;
    }

    /**
     * A doubt when a step's new name has none of the sentence's words — a small model translated it, or made it up —:
     * empty when it has one, or the name is a step's caption already (refused then).
     */
    public static Said nameNotSaid(String sentence, ChatCommand read) {
        if (!(read instanceof ChatCommand.Rename rename)) return Said.NOTHING;
        // the words as written, never those that stand for them: "Open" stands for "ouvrir", a name translated
        List<String> name = wordsEach(rename.caption()).stream().map(List::getFirst).toList();
        List<String> said = wordsEach(sentence).stream().map(List::getFirst).toList();
        if (name.isEmpty() || name.stream().anyMatch(said::contains)) return Said.NOTHING;
        return Said.of("words.nameNotSaid", rename.caption());
    }

    /** The login named, never as a place: "move the login after step 5", "déplace la connexion", but not "after the login". */
    private static final Pattern THE_LOGIN = Pattern.compile("(?U)(?<!(?:before|after|avant|apr[eè]s)\\s(?:the\\s|la\\s)?)(?<!\\p{L})"
            + "(?:log(?:s|ging)?\\s+in|login|sign(?:ing)?\\s+in|connexion|se\\s+connecter)(?!\\p{L})");

    /**
     * Why an edit read may not be the one meant when the sentence names the login, step {@code login}, and the edit
     * reads none of it: a small model takes another step for it. Empty otherwise.
     */
    public static Said loginDoubt(String sentence, int login, Set<Integer> read) {
        int colon = sentence.indexOf(':');
        String lower = (colon < 0 ? sentence : sentence.substring(0, colon)).toLowerCase(Locale.ROOT).replace('’', '\'');
        if (read.isEmpty() || read.contains(login) || !THE_LOGIN.matcher(lower).find()) return Said.NOTHING;
        return Said.of("words.namesTheLogin", login);
    }

    /**
     * Why an edit read may not be the one meant when the sentence names, by its words alone, a step that no step of
     * the test has — "remove the attachments step" —: the model then picked one. Only for an edit of steps that are
     * there — taken out, moved, swapped, copied, renamed, its check dropped —, never one whose words are new: a step
     * added, a check or a change asked. Empty when a number or a place names the steps, or every step is named.
     */
    public static Said noneHasThem(String sentence, List<PlanStep> steps, ChatCommand read) {
        boolean ofStepsThere = read instanceof ChatCommand.Remove || read instanceof ChatCommand.Move || read instanceof ChatCommand.MoveToEdge
                || read instanceof ChatCommand.Swap || read instanceof ChatCommand.Duplicate || read instanceof ChatCommand.Rename
                || read instanceof ChatCommand.DropCheck;
        String lower = sentence.toLowerCase(Locale.ROOT);
        if (!ofStepsThere || sentence.matches("(?s).*\\d.*") || BY_PLACE.matcher(lower).find() || ALL_STEPS.matcher(lower).find()) return Said.NOTHING;
        int colon = sentence.indexOf(':');
        String named = (colon < 0 ? sentence : sentence.substring(0, colon)).replaceAll("\"[^\"]*\"|“[^”]*”|«[^»]*»", " ");
        List<String> asked = words(named);
        if (asked.isEmpty() || steps.stream().anyMatch(step -> shares(asked, words(text(step))))) return Said.NOTHING;
        return Said.of("words.noStepHasThem");
    }

    /** How many of these words a step has. */
    private static long shared(String text, PlanStep step) {
        List<String> stepWords = words(text(step));
        return wordsEach(text).stream().filter(one -> shares(one, stepWords)).count();
    }

    /**
     * Why several steps read may not be those meant, when the words name one thing: one step has more of them than
     * every step read but itself; empty when no step stands out so.
     */
    private static Said mostlyOne(String words, List<PlanStep> steps, int first, List<Integer> named) {
        int best = namedBest(words, steps);
        if (best < 0) return Said.NOTHING;
        long most = shared(words, steps.get(best));
        List<Integer> rest = named.stream().filter(number -> number != first + best).toList();
        if (!rest.stream().allMatch(number -> shared(words, steps.get(number - first)) < most)) return Said.NOTHING;
        if (named.contains(first + best)) return Said.of("words.mostlyOne", first + best, captions(steps, first, List.of(first + best)), joined(rest));
        return Said.of("words.fewerThanMany", joined(named), first + best, captions(steps, first, List.of(first + best)));
    }

    /** The index of the one step that has the most of these words; -1 when none has any, or two have as many. */
    static int namedBest(String text, List<PlanStep> steps) {
        List<List<String>> asked = wordsEach(text);
        int best = -1, most = 0, mostExact = 0;
        boolean alone = false;
        for (int i = 0; i < steps.size(); i++) {
            List<String> stepWords = words(text(steps.get(i)));
            int shared = (int) asked.stream().filter(one -> shares(one, stepWords)).count();
            // a tie goes to the step with more of the user's own words as they are: "the booking" is the step that
            // checks "Booking confirmed", not "Open my bookings"
            List<String> own = wordsEach(text(steps.get(i))).stream().map(List::getFirst).toList();
            int exact = (int) asked.stream().filter(one -> own.contains(one.getFirst())).count();
            if (shared > most || shared == most && shared > 0 && exact > mostExact) {
                best = i;
                most = shared;
                mostExact = exact;
                alone = true;
            } else if (shared == most && shared > 0 && exact == mostExact) {
                alone = false;
            }
        }
        return alone ? best : -1;
    }


    /** "3", "3 and 5", "3, 4 and 5": every number said, never a range. */
    private static Said joined(List<Integer> numbers) {
        if (numbers.size() == 1) return Said.asIs(String.valueOf(numbers.getFirst()));
        return Said.of("numbers.list", numbers.subList(0, numbers.size() - 1).stream().map(String::valueOf).collect(Collectors.joining(", ")),
                numbers.getLast());
    }

    private static String captions(List<PlanStep> steps, int first, List<Integer> numbers) {
        return numbers.stream().map(number -> steps.get(number - first).action().caption().replaceAll("[.\\s]+$", ""))
                .collect(Collectors.joining("; "));
    }

    /** What a step says of itself: its explanation, what it clicks or types, its check — never a stand-in for the login. */
    static String text(PlanStep step) {
        StringBuilder text = new StringBuilder();
        for (BrowserStep each : step.expected() == null ? List.of(step.action()) : List.of(step.action(), step.expected())) {
            text.append(' ').append(each.caption());
            if (each.target() != null) text.append(' ').append(each.target().text());
            if (each.value() != null && !BrowserStep.holdsAPlaceholder(each.value())) text.append(' ').append(each.value());
        }
        return text.toString();
    }

    /** The words of a text that may name a step: lower case, without accents, three letters or more, then those that stand for each. */
    public static List<String> words(String text) {
        return wordsEach(text).stream().flatMap(List::stream).toList();
    }

    /** A text's own words that can name something, each once, written without accents. */
    public static List<String> each(String text) { return wordsEach(text).stream().map(List::getFirst).distinct().toList(); }

    /** How many of a text's own words, each counted once, are in a name; those {@code leftOut} aside. */
    public static long shared(String text, List<String> leftOut, String name) {
        List<String> named = words(name);
        return wordsEach(text).stream().distinct().filter(one -> !leftOut.contains(one.getFirst()) && shares(one, named)).count();
    }

    /** Each word of a text that may name a step, with the words that stand for it: what is counted is the user's own. */
    static List<List<String>> wordsEach(String text) {
        String plain = Normalizer.normalize(text, Normalizer.Form.NFD).replaceAll("\\p{M}+", "").toLowerCase(Locale.ROOT);
        plain = LOG_OUT.matcher(LOG_IN.matcher(plain).replaceAll("login")).replaceAll("logout");
        plain = USERNAME.matcher(plain).replaceAll("username");
        List<List<String>> each = new ArrayList<>();
        Matcher word = WORD.matcher(plain);
        while (word.find()) {
            String one = word.group();
            if (one.length() < 3 || NOT_NAMES.contains(one)) continue;
            List<String> same = new ArrayList<>(List.of(one));
            same.addAll(SameWords.others(one));
            // "log", which "Log out" begins with too, never stands for the login once it is one word
            if (one.equals("login")) same.remove("log");
            each.add(same);
        }
        return each;
    }

    /**
     * Whether a word of one is a word of the other, or begins it: "pay" and "payment", "borrow" and "borrowing" — or is
     * its "-ing" form without the "e" it drops: "choosing" and "choose".
     */
    public static boolean shares(List<String> asked, List<String> stepWords) {
        return asked.stream().anyMatch(one -> stepWords.stream().anyMatch(other -> one.startsWith(other) || other.startsWith(one)
                || droppedE(one, other) || droppedE(other, one)));
    }

    /** "choosing" for "choose", "typing" for "type": a stem of three letters or more, the verb that stem plus "e". */
    private static boolean droppedE(String gerund, String verb) {
        return gerund.endsWith("ing") && gerund.length() >= 6 && verb.equals(gerund.substring(0, gerund.length() - 3) + "e");
    }
}
