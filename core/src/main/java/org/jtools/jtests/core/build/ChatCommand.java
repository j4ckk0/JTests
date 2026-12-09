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
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What a message of the chat asks, read by JTests itself when it is a simple change of the steps — "remove step 3",
 * "move step 4 before step 2" — or one in words of one step — "change step 2: click the cart instead" —; anything
 * else is what the test should do next, for the model. Step numbers are the ones the list shows: opening the site step 1, the login 2.
 * English and French. The page's step buttons send these records as they are, never a sentence to read back: each
 * gives the sentence the user would have typed for it ({@link #said}), which the conversation shows.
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

    record Remove(int number) implements ChatCommand {
        @Override
        public String said() { return "remove step " + number; }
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

    String STEP = "(?:the\\s+)?(?:step|l'[ée]tape|[ée]tape)\\s*(\\d+)";
    Pattern REMOVE = Pattern.compile("(?:remove|delete|drop|supprimer?|supprimez|enlever|enl[eè]ve)\\s+" + STEP + "\\s*[.!]?");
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
        String lower = said.toLowerCase(Locale.ROOT);
        if (LOGIN_BY_HAND.matcher(lower).matches()) return new LoginByHand();
        Matcher remove = REMOVE.matcher(lower);
        if (remove.matches()) return new Remove(Integer.parseInt(remove.group(1)));
        Matcher move = MOVE.matcher(lower);
        if (move.matches()) {
            boolean before = move.group(2).equals("before") || move.group(2).equals("avant");
            return new Move(Integer.parseInt(move.group(1)), Integer.parseInt(move.group(3)), before);
        }
        Matcher rename = RENAME.matcher(lower);
        if (rename.matches()) return new Rename(Integer.parseInt(rename.group(1)), said.substring(rename.start(2)).strip());
        Matcher change = CHANGE.matcher(lower);
        if (change.matches()) return new Change(Integer.parseInt(change.group(1)), said.substring(change.start(2)).strip());
        return new Build(said);
    }
}
