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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Said;

/**
 * What a message of the chat asks, read by JTests itself when it is a simple change of the steps — "remove step 3",
 * "remove steps 5 to 8", "remove the last 2 steps", "move steps 5 to 7 after step 2", "swap steps 3 and 4" — or one in
 * words — "change step 2: click the cart instead", "after step 3: open the cart", "step 4 should check: the cart
 * shows 1" —; anything else is what the test
 * should do next, for the model. Step numbers are the ones the list shows:
 * opening the site step 1, the login 2, in figures or in words up to twenty. English and French, a "please" around
 * them taken off. A message that starts as
 * a change of the steps and names one, but that JTests cannot read, is {@link Unclear}: never asked of the model as
 * steps to add; the model reads it as one edit of the closed set ({@link EditAnswer}), which the chat says back, and
 * does only once the user says {@link Yes}. The page's step buttons send these records as they are, never a sentence
 * to read back: each gives the sentence the user would have typed for it ({@link #said}), which the conversation shows.
 */
public sealed interface ChatCommand {

    /**
     * The sentence the user would type for it, in English: what the conversation shows when a button asked it, so
     * that the chat reads the same either way. {@link #read} reads it back as this command.
     */
    String said();

    /** What the test should do (next): the model finds the steps. */
    record Build(String request) implements ChatCommand {
        @Override
        public String said() { return request; }
    }

    /** Steps removed, by their numbers: in ascending order, each once. */
    record Remove(List<Integer> numbers) implements ChatCommand {

        public Remove {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to remove");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        /** One step removed: what the page's Delete button asks. */
        public Remove(int number) { this(List.of(number)); }

        /** "remove step 5", "remove steps 5 and 7", "remove steps 5 to 8", "remove steps 2, 4 and 7". */
        @Override
        public String said() { return "remove " + described(numbers); }
    }

    /** The last {@code count} steps removed. */
    record RemoveLast(int count) implements ChatCommand {
        @Override
        public String said() { return count == 1 ? "remove the last step" : "remove the last " + count + " steps"; }
    }

    /** Every step after step {@code number} removed. */
    record RemoveAfter(int number) implements ChatCommand {
        @Override
        public String said() { return "remove the steps after step " + number; }
    }

    /** Steps put just before step {@code target}, or just after it, in their order: in ascending order, each once. */
    record Move(List<Integer> numbers, int target, boolean before) implements ChatCommand {

        public Move {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to move");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        /** One step moved: what the page's arrows ask. */
        public Move(int number, int target, boolean before) { this(List.of(number), target, before); }

        @Override
        public String said() { return "move " + described(numbers) + (before ? " before step " : " after step ") + target; }
    }

    /** Steps put at the start of the test's steps — after its login —, or at their end, in their order. */
    record MoveToEdge(List<Integer> numbers, boolean start) implements ChatCommand {

        public MoveToEdge {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to move");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        @Override
        public String said() { return "move " + described(numbers) + (start ? " to the start" : " to the end"); }
    }

    /** Two steps, each put where the other was. */
    record Swap(int first, int second) implements ChatCommand {
        @Override
        public String said() { return "swap steps " + first + " and " + second; }
    }

    /**
     * Steps for what the user says, inserted just before step {@code number}, or just after it — {@link #START}: before
     * every step, after the login —; the model finds them there, and the steps after them are played again.
     */
    record Insert(int number, boolean before, String request) implements ChatCommand {

        /** Where the test's own steps start: after opening the site and the login. */
        public static final int START = 0;

        @Override
        public String said() {
            return number == START ? "at the start: " + request : (before ? "before step " : "after step ") + number + ": " + request;
        }
    }

    /**
     * Step {@code number}'s expected result found again for what the user says it should check: the model finds the
     * check on the page as the step leaves it, and it replaces the one the step had, once it holds.
     */
    record Expect(int number, String request) implements ChatCommand {
        @Override
        public String said() { return "step " + number + " should check: " + request; }
    }

    /** The expected results of those steps dropped: they are kept without one. In ascending order, each once. */
    record DropCheck(List<Integer> numbers) implements ChatCommand {

        public DropCheck {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step named");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        /** One step's check dropped: what the page's button asks. */
        public DropCheck(int number) { this(List.of(number)); }

        @Override
        public String said() { return "drop the check" + (numbers.size() == 1 ? "" : "s") + " of " + described(numbers); }
    }

    /** Steps done again right after the last of them, in their order, each with its check: in ascending order, each once. */
    record Duplicate(List<Integer> numbers) implements ChatCommand {

        public Duplicate {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to duplicate");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        @Override
        public String said() { return "duplicate " + described(numbers); }
    }

    /**
     * A value replaced in every step that types it, chooses it or checks it — and in their explanations —: "use
     * “Bob” instead of “Alice” everywhere". The test is then played to see its steps still work.
     */
    record ReplaceValue(String from, String to) implements ChatCommand {

        public ReplaceValue {
            if (from == null || from.isBlank() || to == null || from.equals(to)) throw new IllegalArgumentException("nothing to replace");
        }

        @Override
        public String said() { return "replace \"" + from + "\" with \"" + to + "\" everywhere"; }
    }

    /**
     * Several checks or changes, each of a step of its own, read by the model from one sentence — "add a check after
     * every step" —: done one after another, undone as one. Never typed: its words are its edits'.
     */
    record Several(List<ChatCommand> edits) implements ChatCommand {

        public Several {
            if (edits == null || edits.size() < 2) throw new IllegalArgumentException("several edits, not " + edits);
            Set<Integer> steps = new java.util.HashSet<>();
            for (ChatCommand edit : edits) {
                int number = switch (edit) {
                    case Expect expect -> expect.number();
                    case Change change -> change.number();
                    default -> throw new IllegalArgumentException("only checks and changes, not " + edit);
                };
                if (!steps.add(number)) throw new IllegalArgumentException("step " + number + " edited twice");
            }
            edits = List.copyOf(edits);
        }

        /**
         * Each edit's words — "step 2 should check: the total; step 4 should check: the receipt" —, or once for checks
         * that all ask the same, as "add a check after every step" reads: "steps 2 to 7 should each check: what the
         * step did".
         */
        @Override
        public String said() {
            List<String> asked = edits.stream().map(edit -> edit instanceof Expect expect ? expect.request() : null).distinct().toList();
            if (asked.size() == 1 && asked.getFirst() != null) {
                List<Integer> numbers = edits.stream().map(edit -> ((Expect) edit).number()).sorted().toList();
                return described(numbers) + " should each check: " + asked.getFirst();
            }
            return edits.stream().map(ChatCommand::said).collect(Collectors.joining("; "));
        }
    }

    /** The test's steps said in the chat, as the list shows them: nothing changes. */
    record ShowSteps() implements ChatCommand {
        @Override
        public String said() { return "show the steps"; }
    }

    /** What step {@code number} does, and what it checks, said in the chat: nothing changes. */
    record Explain(int number) implements ChatCommand {
        @Override
        public String said() { return "what does step " + number + " do?"; }
    }

    /** The test's login done by hand from now on: the test pauses there for a person to log in. */
    record LoginByHand() implements ChatCommand {
        @Override
        public String said() { return "log in by hand"; }
    }

    /** Step {@code number} explained otherwise: what it does, for the person. */
    record Rename(int number, String caption) implements ChatCommand {
        @Override
        public String said() { return "rename step " + number + ": " + caption; }
    }

    /** Step {@code number} replaced by the action that does what the user says. */
    record Change(int number, String instruction) implements ChatCommand {
        @Override
        public String said() { return "change step " + number + ": " + instruction; }
    }

    /** The change JTests said back — a sentence it read with the model — done: "yes", "oui", "do it". */
    record Yes() implements ChatCommand {
        @Override
        public String said() { return "yes"; }
    }

    /** The change JTests said back dropped: "no", "non", "cancel". */
    record No() implements ChatCommand {
        @Override
        public String said() { return "no"; }
    }

    /** The last order that changed the test undone: its steps, login and words as they were before it. */
    record Undo() implements ChatCommand {
        @Override
        public String said() { return "undo"; }
    }

    /** The last order undone done again. */
    record Redo() implements ChatCommand {
        @Override
        public String said() { return "redo"; }
    }

    /**
     * A change of the steps JTests cannot read by itself — "delete the first 2 steps", "remove the steps about the
     * cart" —: never asked of the model as steps to add, which could only fail, or add a step nobody asked for. The
     * model reads it as one edit instead, said back for the user to say yes; when it reads none, the chat says what
     * JTests reads.
     */
    record Unclear(String message) implements ChatCommand {

        /** What JTests reads, for the user to say it so. */
        /** What JTests reads, for the user to say it so (chat.help). */
        public static final Said HELP = Said.of("chat.help");

        @Override
        public String said() { return message; }
    }

    /** Steps by their numbers, said in the chat's language: "step 5", "steps 5 to 8", "les étapes 2, 4 et 7". */
    static Said named(List<Integer> numbers) {
        return Said.count("steps.named", numbers.size(), numbers(numbers));
    }

    /** The same, at the start of a sentence: "Step 5", "Les étapes 2, 4 et 7". */
    static Said namedAtStart(List<Integer> numbers) {
        return Said.count("steps.Named", numbers.size(), numbers(numbers));
    }

    /** Step numbers alone, said in the chat's language: "5", "5 to 8", "2, 4 and 7", "2, 4 et 7". */
    static Said numbers(List<Integer> numbers) {
        if (numbers.size() == 1) return Said.asIs(String.valueOf(numbers.getFirst()));
        if (numbers.size() > 2 && numbers.getLast() - numbers.getFirst() == numbers.size() - 1) {
            return Said.of("numbers.range", numbers.getFirst(), numbers.getLast());
        }
        return Said.of("numbers.list", numbers.subList(0, numbers.size() - 1).stream().map(String::valueOf).collect(Collectors.joining(", ")),
                numbers.getLast());
    }

    /** Steps by their numbers, as a sentence says them: "step 5", "steps 5 and 7", "steps 5 to 8", "steps 2, 4 and 7". */
    static String described(List<Integer> numbers) {
        if (numbers.size() == 1) return "step " + numbers.getFirst();
        if (numbers.size() > 2 && numbers.getLast() - numbers.getFirst() == numbers.size() - 1) {
            return "steps " + numbers.getFirst() + " to " + numbers.getLast();
        }
        return "steps " + numbers.subList(0, numbers.size() - 1).stream().map(String::valueOf).collect(Collectors.joining(", "))
                + " and " + numbers.getLast();
    }

    String STEP = "(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*(\\d+)";
    /** Steps by their numbers: "step 5", "steps 5 to 8", "steps 5-8", "les étapes 5, 6 et 8". */
    String STEPS = "(?:the\\s+|les\\s+)?(?:steps?|l'[ée]tape|[ée]tapes?)\\s*(\\d+(?:\\s*(?:,|and|et|&|to|through|thru|-|–|à|a)\\s*\\d+)*)";
    /** The most steps a range names: a test has far fewer, and a range is expanded number by number. */
    int MOST_STEPS = 500;
    Pattern REMOVE = Pattern.compile("(?:remove|delete|drop|supprimer?|supprimez|enlever|enl[eè]ve)\\s+" + STEPS + "\\s*[.!]?");
    /** Words that only ask nicely, around a change of the steps: "please", "s'il te plaît". */
    // (?U): \\b and \\w know the accented letters of French, which Java's ASCII-only ones do not
    Pattern POLITE_START = Pattern.compile("(?U)^(?:please|pls|kindly|could\\s+you|can\\s+you|would\\s+you|will\\s+you|s'il\\s+te\\s+pla[iî]t"
            + "|s'il\\s+vous\\s+pla[iî]t|stp|svp|peux-tu|pouvez-vous|pourrais-tu|pourriez-vous|veux-tu|voulez-vous|tu\\s+peux|vous\\s+pouvez"
            + "|est-ce\\s+que\\s+(?:tu\\s+peux|vous\\s+pouvez)|veuillez|merci\\s+de)\\b\\s*,?\\s*");
    Pattern POLITE_END = Pattern.compile("(?U)\\s*[,;]?\\s*(?:\\b(?:please|pls|thanks|thank\\s+you|s'il\\s+te\\s+pla[iî]t|s'il\\s+vous\\s+pla[iî]t|stp|svp"
            + "|merci))?\\s*[.!?]*\\s*$");
    Pattern UNDO = Pattern.compile("(?:undo|annuler?|annulez|d[ée]faire|d[ée]fais)(?:\\s+(?:that|it|this|the\\s+last\\s+(?:change|order|edit)"
            + "|[çc]a|cela|la\\s+derni[eè]re\\s+(?:modification|action)))?\\s*[.!]?");
    Pattern REDO = Pattern.compile("(?:redo|refaire|refais|r[ée]tablir|r[ée]tablis)(?:\\s+(?:that|it|this|[çc]a|cela))?\\s*[.!]?");
    /** How a change of the steps starts: what the model is never asked. */
    Pattern EDIT_VERB = Pattern.compile("(?U)^(?:remove|delete|drop|get\\s+rid\\s+of|take\\s+out|move|put|rename|call|describe|change|replace|modify|swap|exchange|reorder|undo|redo|insert|ins[eè]r\\w*"
            + "|duplicate|repeat|copy|dupliqu\\w*|r[ée]p[eè]t\\w*|copi\\w*|supprim\\w*|enl[eè]v\\w*|d[ée]plac\\w*|mets|mettre|renomm\\w*|modifi\\w*|rempla\\w*|[ée]chang\\w*)\\b");
    Pattern YES = Pattern.compile("(?U)(?:yes|y|yep|yeah|ok|okay|sure|do\\s+it|go|go\\s+ahead|right|correct|oui|ouais|d'accord|vas-y|allez-y"
            + "|fais-le|faites-le|c'est\\s+[çc]a|exactement)\\s*[.!]*");
    Pattern NO = Pattern.compile("(?U)(?:no|n|nope|cancel|don't|do\\s+not|non|laisse\\s+tomber|ne\\s+le\\s+fais\\s+pas|pas\\s+[çc]a)\\s*[.!]*");
    /**
     * The steps as the object of the edit verb, on the first line: "remove the steps about the cart", "move the payment
     * step first", "supprime les étapes du panier" — never "move to the next step", "put Tea in the field and go to the
     * next step", a page's own steps reached through a preposition or a second action.
     */
    Pattern STEP_OBJECT = Pattern.compile("(?U)^\\S+\\s+(?:(?!(?:to|on|onto|into|in|at|through|then|and|dans|vers|puis|et|sur|en|jusqu)\\b)"
            + "(?:[\\p{L}\\d'’-]+)\\s+){0,4}?(?:l')?(?:steps?|[ée]tapes?)(?!\\p{L})");
    /**
     * Steps named together as the object of the edit verb, their names joined by "and": "remove the template and
     * reference steps", "drop the cart and the payment steps" — which STEP_OBJECT, stopping at "and" lest it reach a
     * second action's steps, does not see. After "and" come names only, a "the" first: never "put Tea in the field and
     * go to the next step", "change the quantity and follow the steps", a second action's verb and its object.
     */
    Pattern STEP_PAIR = Pattern.compile("(?U)^\\S+\\s+(?:(?!(?:to|on|onto|into|in|at|through|then|and|or)\\b)[\\p{L}\\d'’-]+\\s+){1,4}?"
            + "and\\s+(?:the\\s+)?(?:(?!(?:to|on|onto|into|in|at|through|then|and|or|the|a|an|next|following|remaining|other|these|those)\\b)"
            + "[\\p{L}\\d'’-]+\\s+){1,3}?steps(?!\\p{L})");
    /**
     * A change of the steps said without an edit verb first, on the first line: "the borrow step should press Reserve
     * instead", "no need to check the loan anymore", "add a step before logging out: …", "do the borrow step twice",
     * "check what the borrow and the save steps did" — never "the next step should open the cart", a step to add, nor
     * the page's own steps: "the shipping step should be shown", "check what the payment step shows". Two steps
     * swapped may be named apart: "swap the arrival and the nights steps".
     */
    Pattern EDIT_PHRASE = Pattern.compile("(?U)^(?:the\\s+(?!(?:next|following|new)\\s)(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?\\s+(?:should|must|has\\s+to|needs?\\s+to)(?!\\p{L})(?!\\s+(?:be|appear)(?!\\p{L}))"
            + "|the\\s+(?:[\\p{L}\\d'-]+\\s+){0,6}?steps?\\s+(?:should|must|need\\s+to|needs\\s+to)\\s+be\\s+"
            + "(?:swapped|moved|removed|deleted|renamed|duplicated|repeated|changed|dropped)(?!\\p{L})"
            + "|(?:swap|exchange|[ée]chang\\w*|invers\\w*)\\s(?:(?!(?<!\\p{L})(?:then|and\\s+go|puis)(?!\\p{L}))[^\\n])*?(?<!\\p{L})(?:steps?|[ée]tapes?)(?!\\p{L})"
            + "|l'[ée]tape\\s+(?!suivante)(?:[\\p{L}\\d'-]+\\s+){0,4}?doit(?!\\p{L})"
            + "|(?:no\\s+need\\s+to\\s+check|stop\\s+checking|no\\s+longer\\s+check|(?:don't|dont|do\\s+not)\\s+check\\s+(?:that|whether)"
            + "|ne\\s+v[ée]rifie[sz]?\\s+(?:plus|pas)|ne\\s+(?:plus|pas)\\s+v[ée]rifier|arr[eê]te[sz]?\\s+de\\s+v[ée]rifier)(?!\\p{L})"
            + "|(?:add|ajoute|ajouter)\\s+(?:(?:a|an|another|one|two|\\d+|une|un|deux)\\s+)?(?:new\\s+|nouvelles?\\s+)?(?:steps?|[ée]tapes?)\\s+"
            + "(?:before|after|between|avant|apr[eè]s|entre)(?!\\p{L})"
            + "|do\\s+(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?\\s+(?:twice|again|two\\s+times)(?!\\p{L})"
            + "|check\\s+what\\s+(?:[\\p{L}\\d'-]+\\s+){0,5}?steps?\\s+(?:did|does|do)(?!\\p{L})"
            + "|check\\s+after\\s+(?:[\\p{L}\\d'-]+\\s+){0,4}?steps?(?!\\p{L}))");
    /** Every step at once, or a value replaced everywhere: no single edit, never steps to add. */
    Pattern EVERY_STEP = Pattern.compile("(?U)(?<!\\p{L})(?:every|each|all(?:\\s+of)?(?:\\s+the)?|chaque|toutes\\s+les)\\s+(?:steps?|[ée]tapes?)(?!\\p{L})"
            + "|(?:instead\\s+of|au\\s+lieu\\s+de|[àa]\\s+la\\s+place\\s+de)[^\\n]*(?<!\\p{L})(?:everywhere|partout)(?!\\p{L})");
    /** A step's check named: "the check of the last step", "le résultat attendu". */
    Pattern CHECK_WORD = Pattern.compile("(?<!\\p{L})(?:(?:checks?|v[ée]rifications?)\\s+(?:of|on|for|after|de|des|du|apr[eè]s)|expected\\s+results?"
            + "|r[ée]sultats?\\s+attendus?)(?!\\p{L})");
    /** A step named by its number, or the first or last ones: "step 5", "4 steps", "the first 2 steps", "les 2 premières étapes". */
    Pattern STEP_NAMED = Pattern.compile("(?:steps?|[ée]tapes?)\\s*\\d|\\d+\\s*(?:\\p{L}+\\s+)?(?:steps|[ée]tapes)|(?:first|premi[eè]re?s?)\\s+(?:\\d+\\s+)?(?:steps?|[ée]tapes?)|(?:last|derni[eè]re?s?)\\s+(?:\\d+\\s+)?(?:steps?|[ée]tapes?)");
    String MOVE_VERB = "(?:move|put|d[ée]placer?|d[ée]placez|mettre|mets)\\s+";
    Pattern MOVE = Pattern.compile(MOVE_VERB + STEPS + "\\s+(before|after|avant|apr[eè]s)\\s+" + STEP + "\\s*[.!]?");
    Pattern MOVE_TO_EDGE = Pattern.compile(MOVE_VERB + STEPS + "\\s+(?:to\\s+the\\s+(start|beginning|top|end|bottom)"
            + "|(au\\s+d[ée]but|en\\s+premier|[àa]\\s+la\\s+fin|en\\s+dernier))\\s*[.!]?");
    Pattern SWAP = Pattern.compile("(?:swap|exchange|switch|invert|[ée]changer?|[ée]changez|inverser?|inversez|intervertir|intervertis)\\s+"
            + "(?:the\\s+|les\\s+)?(?:steps?|l'[ée]tape|[ée]tapes?)\\s*(\\d+)\\s*(?:and|with|&|et|avec)\\s*"
            + "(?:(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*)?(\\d+)\\s*[.!]?");
    String REMOVE_VERB = "(?:remove|delete|drop|supprimer?|supprimez|enlever|enl[eè]ve)\\s+";
    Pattern REMOVE_LAST = Pattern.compile(REMOVE_VERB + "(?:the\\s+)?(?:(last\\s+step)|last\\s+(\\d+)\\s+steps|(\\d+)\\s+last\\s+steps"
            + "|(la\\s+derni[eè]re\\s+[ée]tape)|les\\s+(\\d+)\\s+derni[eè]res\\s+[ée]tapes)\\s*[.!]?");
    Pattern REMOVE_AFTER = Pattern.compile(REMOVE_VERB + "(?:everything|all(?:\\s+the)?(?:\\s+steps)?|the\\s+steps|tout|toutes\\s+les\\s+[ée]tapes"
            + "|les\\s+[ée]tapes)\\s+(?:after|apr[eè]s)\\s+" + STEP + "\\s*[.!]?");
    String INSERT_VERB = "(?:(?:insert|add|put|ins[eè]rer?|ins[eè]rez|ajouter?|ajoutez|mets)\\s+)?";
    Pattern INSERT = Pattern.compile(INSERT_VERB + "(before|after|avant|apr[eè]s)\\s+" + STEP + "\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    Pattern INSERT_AT_START = Pattern.compile("(?:" + INSERT_VERB + "(?:at\\s+the\\s+(?:start|beginning)|au\\s+d[ée]but)"
            + "|start\\s+with|begin\\s+with|commencer?\\s+par|commencez\\s+par)\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /** A value as a sentence quotes it: "Bob", 'Bob', “Bob”, « Bob ». */
    String QUOTED = "[\"“”«»']\\s*(.+?)\\s*[\"“”«»']";
    String EVERYWHERE = "(?:everywhere|in\\s+every\\s+step|in\\s+all\\s+(?:the\\s+)?steps|partout|dans\\s+toutes\\s+les\\s+[ée]tapes"
            + "|dans\\s+chaque\\s+[ée]tape)";
    /** "use “Bob” instead of “Alice” everywhere": the new value first. */
    Pattern USE_INSTEAD = Pattern.compile("(?U)(?:use|type|put|mets|mettre|utilise|utiliser|tape|taper)\\s+" + QUOTED
            + "\\s+(?:instead\\s+of|rather\\s+than|au\\s+lieu\\s+de|[àa]\\s+la\\s+place\\s+de)\\s+" + QUOTED + "\\s+" + EVERYWHERE + "\\s*[.!]?");
    /** "replace “Alice” with “Bob” everywhere": the value replaced first. */
    Pattern REPLACE_WITH = Pattern.compile("(?U)(?:replace|change|remplacer?|remplacez|changer?|changez)\\s+" + QUOTED
            + "\\s+(?:with|by|to|par|en)\\s+" + QUOTED + "\\s+" + EVERYWHERE + "\\s*[.!]?");
    Pattern DUPLICATE = Pattern.compile("(?:duplicate|repeat|copy|dupliquer?|dupliquez|r[ée]p[eè]te|r[ée]p[ée]ter|r[ée]p[ée]tez|copier?|copiez)\\s+"
            + STEPS + "(?:\\s+(?:again|once\\s+more|encore(?:\\s+une\\s+fois)?))?\\s*[.!]?");
    Pattern SHOW_STEPS = Pattern.compile("(?:(?:show|list|display|give|montrer?|montrez|afficher?|affichez|lister?|listez|donner?|donnez)(?:\\s*-?\\s*(?:me|moi|nous))?\\s+(?:all\\s+)?"
            + "(?:the\\s+|les\\s+|toutes\\s+les\\s+)?(?:steps|[ée]tapes)(?:\\s+(?:of\\s+the\\s+test|du\\s+test))?"
            + "|what\\s+are\\s+the\\s+steps|quelles\\s+sont\\s+les\\s+[ée]tapes)\\s*[.!]?");
    Pattern EXPLAIN = Pattern.compile("(?:what\\s+does|what\\s+is|explain|describe|que\\s+fait|qu'est-ce\\s+que\\s+fait|explique|d[ée]cris"
            + "|c'est\\s+quoi)\\s+" + STEP + "(?:\\s+do)?\\s*[.!]?");
    /** What a step's expected result is called: "the check of step 4", "la vérification de l'étape 4". */
    String CHECK_NOUN = "(?:the\\s+|a\\s+|la\\s+|les\\s+|une\\s+)?(?:checks?|expected\\s+results?|expectations?|v[ée]rifications?"
            + "|r[ée]sultats?\\s+attendus?)\\s+(?:of|for|on|from|at|to|de|des|du|[àa]|pour|sur)\\s+";
    Pattern DROP_CHECK = Pattern.compile(REMOVE_VERB + CHECK_NOUN + STEPS + "\\s*[.!]?");
    /** "step 4 should check: …", "step 4 should show …", "l'étape 4 doit vérifier que …". */
    Pattern EXPECT_SHOULD = Pattern.compile(STEP + "\\s+(?:should|must|doit|devrait)\\s+(?:check|verify|expect|show|display|v[ée]rifier"
            + "|attendre|montrer|afficher)(?:\\s+(?:that|que|qu'))?\\s*[:,;—–-]?\\s*(.+)", Pattern.DOTALL);
    /** "check at step 4: …", "set the check of step 4: …", "vérifie à l'étape 4 : …". */
    Pattern EXPECT_AT = Pattern.compile("(?:(?:check|verify|expect|v[ée]rifier?|v[ée]rifiez)\\s+(?:at|on|in|for|after|[àa]|pour|sur)\\s+"
            + "|(?:(?:add|set|change|replace|ajouter?|ajoutez|mets|mettre|changer?|changez|remplacer?|remplacez)\\s+)?" + CHECK_NOUN + ")"
            + STEP + "\\s*[:,;—–-]\\s*(.+)", Pattern.DOTALL);
    Pattern LOGIN_BY_HAND = Pattern.compile("(?:log\\s*in|login|sign\\s*in|connexion|se\\s+connecter)\\s+(?:by\\s+hand|manually|[àa]\\s+la\\s+main|manuellement|manuelle)\\s*(?:instead)?\\s*[.!]?");
    Pattern RENAME = Pattern.compile("(?:rename|describe|renommer?|renommez|d[ée]crire|d[ée]cris)\\s+" + STEP + "\\s*(?:as\\s+|comme\\s+)?[:,;-]?\\s*(.+)",
            Pattern.DOTALL);
    Pattern CHANGE = Pattern.compile("(?:change|replace|modify|modifier?|modifiez|remplacer?|remplacez)\\s+" + STEP + "\\s*[:,;-]?\\s*(.+)",
            Pattern.DOTALL);

    /** Numbers said in words, up to twenty, in English and French: what a step reference may say instead of figures. */
    List<String> NUMBER_WORDS = List.of("", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
            "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen", "twenty");
    List<String> MOTS_NOMBRES = List.of("", "un", "deux", "trois", "quatre", "cinq", "six", "sept", "huit", "neuf", "dix", "onze", "douze",
            "treize", "quatorze", "quinze", "seize", "dix-sept", "dix-huit", "dix-neuf", "vingt");
    /** A number in words: the longest first, "dix-sept" before "dix", "seventeen" before "seven". */
    String NUMBER_WORD = "(?:" + java.util.stream.Stream.concat(NUMBER_WORDS.stream(), MOTS_NOMBRES.stream()).filter(word -> !word.isEmpty())
            .distinct().sorted(java.util.Comparator.comparingInt(String::length).reversed()).collect(Collectors.joining("|")) + "|une)(?![\\p{L}-])";
    /** The numbers of a step reference: "step two", "steps five to seven", "les étapes deux et trois" — \\b would see no word start in "étapes". */
    Pattern STEP_NUMBER_WORDS = Pattern.compile("(?<![\\p{L}\\d])(?:steps?|[ée]tapes?)\\s+((?:\\d+|" + NUMBER_WORD + ")(?:\\s*(?:,|and|et|&|to|through|thru|-|–|à)\\s*"
            + "(?:\\d+|" + NUMBER_WORD + "))*)");
    /** How many of the first or last steps: "the last two steps", "the two last steps", "les deux dernières étapes". */
    Pattern COUNT_WORDS = Pattern.compile("(?<![\\p{L}\\d])(?:(?:last|first|derni[eè]res|premi[eè]res)\\s+(" + NUMBER_WORD + ")|(" + NUMBER_WORD
            + ")\\s+(?:last|first|derni[eè]res|premi[eè]res))\\s+(?:steps|[ée]tapes)(?![\\p{L}\\d])");

    /** A numbered item's mark at the start of a line: "1. ", "2) ". */
    Pattern NUMBERED = Pattern.compile("\\d{1,2}[.)]\\s+");
    /** A numbered item's mark anywhere in a numbered line: "1. log in 2. add the backpack". */
    Pattern NUMBER_MARK = Pattern.compile("(?:^|\\s)\\d{1,2}[.)]\\s+");
    Pattern BULLET = Pattern.compile("[-*•]\\s+");

    /**
     * The steps a message asks for, in order: one per line, or per numbered item — "1. log in 2. add the backpack"
     * asks for two —, their numbers and bullets taken off.
     */
    static List<String> stepsAsked(String message) {
        List<String> steps = new ArrayList<>();
        for (String line : message.strip().split("\\R")) {
            String item = line.strip();
            if (NUMBERED.matcher(item).lookingAt()) {
                for (String part : NUMBER_MARK.split(item)) {
                    String step = part.strip().replaceAll("[;,]+$", "").strip();
                    if (!step.isEmpty()) steps.add(step);
                }
            } else {
                Matcher bullet = BULLET.matcher(item);
                if (bullet.lookingAt()) item = item.substring(bullet.end());
                if (!item.isBlank()) steps.add(item.strip());
            }
        }
        return steps.isEmpty() ? List.of(message.strip()) : List.copyOf(steps);
    }

    /** What the message asks. */
    static ChatCommand read(String message) {
        String said = message.strip();
        String asked = inFigures(polite(said));
        String lower = lowered(asked);
        if (YES.matcher(lower).matches()) return new Yes();
        if (NO.matcher(lower).matches()) return new No();
        if (LOGIN_BY_HAND.matcher(lower).matches()) return new LoginByHand();
        if (UNDO.matcher(lower).matches()) return new Undo();
        if (REDO.matcher(lower).matches()) return new Redo();
        Matcher use = USE_INSTEAD.matcher(lower);
        if (use.matches()) return replaced(asked, use, 2, 1);
        Matcher replace = REPLACE_WITH.matcher(lower);
        if (replace.matches()) return replaced(asked, replace, 1, 2);
        if (SHOW_STEPS.matcher(lower).matches()) return new ShowSteps();
        Matcher explain = EXPLAIN.matcher(lower);
        if (explain.matches()) return new Explain(Integer.parseInt(explain.group(1)));
        Matcher duplicate = DUPLICATE.matcher(lower);
        if (duplicate.matches()) {
            List<Integer> numbers = numbers(duplicate.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new Duplicate(numbers);
        }
        Matcher drop = DROP_CHECK.matcher(lower);
        if (drop.matches()) {
            List<Integer> numbers = numbers(drop.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new DropCheck(numbers);
        }
        for (Pattern expect : List.of(EXPECT_SHOULD, EXPECT_AT)) {
            Matcher check = expect.matcher(lower);
            if (check.matches()) return new Expect(Integer.parseInt(check.group(1)), asked.substring(check.start(2)).strip());
        }
        Matcher last = REMOVE_LAST.matcher(lower);
        if (last.matches()) {
            String count = last.group(2) != null ? last.group(2) : last.group(3) != null ? last.group(3) : last.group(5);
            return new RemoveLast(count == null ? 1 : Integer.parseInt(count));
        }
        Matcher after = REMOVE_AFTER.matcher(lower);
        if (after.matches()) return new RemoveAfter(Integer.parseInt(after.group(1)));
        Matcher remove = REMOVE.matcher(lower);
        if (remove.matches()) {
            List<Integer> numbers = numbers(remove.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new Remove(numbers);
        }
        Matcher edge = MOVE_TO_EDGE.matcher(lower);
        if (edge.matches()) {
            List<Integer> numbers = numbers(edge.group(1));
            String where = edge.group(2) != null ? edge.group(2) : edge.group(3);
            boolean start = where.matches("start|beginning|top|au\\s+d[ée]but|en\\s+premier");
            return numbers.isEmpty() ? new Unclear(said) : new MoveToEdge(numbers, start);
        }
        Matcher move = MOVE.matcher(lower);
        if (move.matches()) {
            List<Integer> numbers = numbers(move.group(1));
            boolean before = move.group(2).equals("before") || move.group(2).equals("avant");
            return numbers.isEmpty() ? new Unclear(said) : new Move(numbers, Integer.parseInt(move.group(3)), before);
        }
        Matcher swap = SWAP.matcher(lower);
        if (swap.matches()) return new Swap(Integer.parseInt(swap.group(1)), Integer.parseInt(swap.group(2)));
        Matcher atStart = INSERT_AT_START.matcher(lower);
        if (atStart.matches()) return new Insert(Insert.START, true, asked.substring(atStart.start(1)).strip());
        Matcher insert = INSERT.matcher(lower);
        if (insert.matches()) {
            boolean before = insert.group(1).equals("before") || insert.group(1).equals("avant");
            return new Insert(Integer.parseInt(insert.group(2)), before, asked.substring(insert.start(3)).strip());
        }
        Matcher rename = RENAME.matcher(lower);
        if (rename.matches()) return new Rename(Integer.parseInt(rename.group(1)), asked.substring(rename.start(2)).strip());
        Matcher change = CHANGE.matcher(lower);
        if (change.matches()) return new Change(Integer.parseInt(change.group(1)), asked.substring(change.start(2)).strip());
        // an edit verb, then the steps or a check named — or every step at once: a change of the steps, never steps to add
        String firstLine = lower.lines().findFirst().orElse("");
        if (EDIT_VERB.matcher(lower).find() && (STEP_NAMED.matcher(lower).find() || STEP_OBJECT.matcher(firstLine).find()
                || STEP_PAIR.matcher(firstLine).find() || CHECK_WORD.matcher(firstLine).find())) {
            return new Unclear(said);
        }
        if (EVERY_STEP.matcher(firstLine).find() || EDIT_PHRASE.matcher(firstLine).find()) return new Unclear(said);
        return new Build(said);
    }

    /**
     * The message with the numbers of its step references in figures — "remove the last two steps" is "remove the last
     * 2 steps", "move steps five to seven after step two" is "move steps 5 to 7 after step 2" —, the rest as it was:
     * "rename step three: Open two carts" keeps "two carts".
     */
    static String inFigures(String asked) {
        String lower = lowered(asked);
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

    /** The text in lower case, its apostrophes straight: what the patterns read. */
    private static String lowered(String text) {
        return text.toLowerCase(Locale.ROOT).transform(ChatCommand::straightApostrophes);
    }

    /**
     * The message as the patterns read it: the typographic apostrophes a phone or a French keyboard types — "l’étape"
     * — made straight, one character for one, so that the offsets in the message stay true.
     */
    static String straightApostrophes(String text) {
        return text.replace('’', '\'').replace('‘', '\'').replace('ʼ', '\'');
    }

    /** The value replaced, and its new one, as the user wrote them; unclear when they are the same. */
    private static ChatCommand replaced(String asked, Matcher found, int from, int to) {
        String was = asked.substring(found.start(from), found.end(from)), now = asked.substring(found.start(to), found.end(to));
        return was.equals(now) ? new Unclear(asked) : new ReplaceValue(was, now);
    }

    /**
     * The message without the words that only ask nicely around it: "please remove step 5, thanks" is "remove step 5",
     * "could you please remove step 5?" too, "s'il te plaît, supprime l'étape 5" is "supprime l'étape 5".
     */
    private static String polite(String said) {
        String asked = said;
        for (Matcher start = POLITE_START.matcher(lowered(asked)); start.lookingAt(); start = POLITE_START.matcher(lowered(asked))) {
            asked = asked.substring(start.end());
        }
        Matcher end = POLITE_END.matcher(lowered(asked));
        return end.find() ? asked.substring(0, end.start()).strip() : asked.strip();
    }

    /**
     * The step numbers a list says, in order, each once: "5 to 8", "5-8", "5, 6 and 8", "5 à 8"; empty when it cannot
     * be read — a range of more than {@value #MOST_STEPS} steps, or two separators in a row.
     */
    private static List<Integer> numbers(String list) {
        TreeSet<Integer> numbers = new TreeSet<>();
        String ranges = list.replaceAll("(?U)\\s*(?:to|through|thru|–|à|\\ba\\b)\\s*", "-");
        for (String part : ranges.split("(?U)\\s*(?:,|\\band\\b|\\bet\\b|&)\\s*")) {
            String[] bounds = part.strip().split("\\s*-\\s*");
            if (bounds.length < 1 || bounds.length > 2 || bounds[0].isEmpty()) return List.of();
            try {
                int from = Integer.parseInt(bounds[0]), to = bounds.length == 2 ? Integer.parseInt(bounds[1]) : from;
                if (Math.abs(to - from) >= MOST_STEPS) return List.of();
                for (int number = Math.min(from, to); number <= Math.max(from, to); number++) numbers.add(number);
            } catch (NumberFormatException unreadable) {
                return List.of();
            }
        }
        return List.copyOf(numbers);
    }
}
