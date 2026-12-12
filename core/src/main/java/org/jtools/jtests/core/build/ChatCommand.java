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
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * What a message of the chat asks, read by JTests itself when it is a simple change of the steps — "remove step 3",
 * "remove steps 5 to 8", "move step 4 before step 2" — or one in words of one step — "change step 2: click the cart
 * instead" —; anything else is what the test should do next, for the model. Step numbers are the ones the list shows:
 * opening the site step 1, the login 2. English and French, a "please" around them taken off. A message that starts as
 * a change of the steps and names one, but that JTests cannot read, is {@link Unclear}: never sent to the model, which
 * answers only with an action on the page. The page's step buttons send these records as they are, never a sentence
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

    /** Step {@code number} put just before step {@code target}, or just after it. */
    record Move(int number, int target, boolean before) implements ChatCommand {
        @Override
        public String said() { return "move step " + number + (before ? " before step " : " after step ") + target; }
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
     * A change of the steps JTests cannot read — "delete the last 4 steps", "move steps 5 to 8 after step 2" —: the
     * chat says what it reads instead. Sent to the model, it could only fail, or add a step nobody asked for.
     */
    record Unclear(String message) implements ChatCommand {

        /** What JTests reads, for the user to say it so. */
        public static final String HELP = "I can't read that change of the steps. I understand: “remove step 5”, “remove steps 5 to 8”, "
                + "“remove steps 5, 6 and 8”, “move step 4 before step 2”, “change step 3: click the cart instead”, "
                + "“rename step 3: Open the cart”, “log in by hand”, “undo”, “redo” — one change per message. "
                + "To ask for an action on the page, say it without a step number.";

        @Override
        public String said() { return message; }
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
    Pattern POLITE_START = Pattern.compile("^(?:please|pls|kindly|could you|can you|would you|peux-tu|pouvez-vous|merci de)\\b\\s*,?\\s*");
    Pattern POLITE_END = Pattern.compile("\\s*[,;]?\\s*(?:\\b(?:please|pls|thanks|thank you|s'il te pla[iî]t|s'il vous pla[iî]t|stp|svp|merci))?\\s*[.!]*\\s*$");
    Pattern UNDO = Pattern.compile("(?:undo|annuler?|annulez|d[ée]faire|d[ée]fais)(?:\\s+(?:that|it|this|the\\s+last\\s+(?:change|order|edit)"
            + "|[çc]a|cela|la\\s+derni[eè]re\\s+(?:modification|action)))?\\s*[.!]?");
    Pattern REDO = Pattern.compile("(?:redo|refaire|refais|r[ée]tablir|r[ée]tablis)(?:\\s+(?:that|it|this|[çc]a|cela))?\\s*[.!]?");
    /** How a change of the steps starts: what the model is never asked. */
    Pattern EDIT_VERB = Pattern.compile("^(?:remove|delete|drop|move|put|rename|describe|change|replace|modify|swap|reorder|undo|redo"
            + "|supprim\\w*|enl[eè]v\\w*|d[ée]plac\\w*|mets|mettre|renomm\\w*|modifi\\w*|rempla\\w*|[ée]chang\\w*)\\b");
    /** A step named by its number, or the last ones: "step 5", "4 steps", "the last step", "les dernières étapes". */
    Pattern STEP_NAMED = Pattern.compile("(?:steps?|[ée]tapes?)\\s*\\d|\\d+\\s*(?:steps|[ée]tapes)|(?:last|derni[eè]re?s?)\\s+(?:\\d+\\s+)?(?:steps?|[ée]tapes?)");
    Pattern MOVE = Pattern.compile("(?:move|put|d[ée]placer?|d[ée]placez|mettre|mets)\\s+" + STEP
            + "\\s+(before|after|avant|apr[eè]s)\\s+" + STEP + "\\s*[.!]?");
    Pattern LOGIN_BY_HAND = Pattern.compile("(?:log\\s*in|login|sign\\s*in|connexion|se\\s+connecter)\\s+(?:by\\s+hand|manually|[àa]\\s+la\\s+main|manuellement|manuelle)\\s*(?:instead)?\\s*[.!]?");
    Pattern RENAME = Pattern.compile("(?:rename|describe|renommer?|renommez|d[ée]crire|d[ée]cris)\\s+" + STEP + "\\s*(?:as\\s+|comme\\s+)?[:,;-]?\\s*(.+)",
            Pattern.DOTALL);
    Pattern CHANGE = Pattern.compile("(?:change|replace|modify|modifier?|modifiez|remplacer?|remplacez)\\s+" + STEP + "\\s*[:,;-]?\\s*(.+)",
            Pattern.DOTALL);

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
        String asked = polite(said);
        String lower = asked.toLowerCase(Locale.ROOT);
        if (LOGIN_BY_HAND.matcher(lower).matches()) return new LoginByHand();
        if (UNDO.matcher(lower).matches()) return new Undo();
        if (REDO.matcher(lower).matches()) return new Redo();
        Matcher remove = REMOVE.matcher(lower);
        if (remove.matches()) {
            List<Integer> numbers = numbers(remove.group(1));
            return numbers.isEmpty() ? new Unclear(said) : new Remove(numbers);
        }
        Matcher move = MOVE.matcher(lower);
        if (move.matches()) {
            boolean before = move.group(2).equals("before") || move.group(2).equals("avant");
            return new Move(Integer.parseInt(move.group(1)), Integer.parseInt(move.group(3)), before);
        }
        Matcher rename = RENAME.matcher(lower);
        if (rename.matches()) return new Rename(Integer.parseInt(rename.group(1)), asked.substring(rename.start(2)).strip());
        Matcher change = CHANGE.matcher(lower);
        if (change.matches()) return new Change(Integer.parseInt(change.group(1)), asked.substring(change.start(2)).strip());
        if (EDIT_VERB.matcher(lower).find() && STEP_NAMED.matcher(lower).find()) return new Unclear(said);
        return new Build(said);
    }

    /** The message without the words that only ask nicely around it: "please remove step 5, thanks" is "remove step 5". */
    private static String polite(String said) {
        Matcher start = POLITE_START.matcher(said.toLowerCase(Locale.ROOT));
        String asked = start.lookingAt() ? said.substring(start.end()) : said;
        Matcher end = POLITE_END.matcher(asked.toLowerCase(Locale.ROOT));
        return end.find() ? asked.substring(0, end.start()).strip() : asked.strip();
    }

    /**
     * The step numbers a list says, in order, each once: "5 to 8", "5-8", "5, 6 and 8", "5 à 8"; empty when it cannot
     * be read — a range of more than {@value #MOST_STEPS} steps, or two separators in a row.
     */
    private static List<Integer> numbers(String list) {
        TreeSet<Integer> numbers = new TreeSet<>();
        String ranges = list.replaceAll("\\s*(?:to|through|thru|–|à|\\ba\\b)\\s*", "-");
        for (String part : ranges.split("\\s*(?:,|\\band\\b|\\bet\\b|&)\\s*")) {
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
