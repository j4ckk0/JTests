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

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

import org.jtools.jtests.core.Said;

/**
 * What a message of the chat asks, read by JTests itself ({@link ChatReader}), in English and French: a simple change
 * of the steps ("remove steps 5 to 8", "change step 2: click the cart instead"), small talk, a question; anything else
 * is what the test should do next, for the model. Step numbers are the list's: opening the site step 1, the login 2. A
 * change of the steps JTests cannot read is {@link Unclear}: never asked of the model as steps to add, but read by it
 * as one edit, said back, done on a {@link Yes}. The page's buttons send these records as they are, each shown as its
 * {@link #said}.
 */
public sealed interface ChatCommand {

    /**
     * The sentence the user would type for it, in English: what the conversation shows when a button asked it, so
     * that the chat reads the same either way. {@link #read} reads it back as this command.
     */
    Said said();

    /** What a command does to the test, which decides how the conversation takes it. */
    enum Effect {
        /** A question — about the steps, the site or JTests —, or small talk: answered, nothing changed; a change said back still waits. */
        QUESTION,
        /** A change done at once, kept for undo at once. */
        AT_ONCE,
        /** A change the builder does on its thread, with the model or the browser: kept for undo once it has finished. */
        BY_THE_BUILDER,
        /** "Let me show you" and "done": taken while the user shows what to do; "done" is kept for undo as the builder's. */
        SHOWING,
        /** Undo and redo: the history itself. */
        HISTORY,
        /** Yes and no: the answer to a change said back. */
        ANSWER
    }

    /** What this command does to the test: one case per command, so that a new one must say. */
    default Effect effect() {
        return switch (this) {
            case ShowSteps _, Explain _, Talk _, Ask _ -> Effect.QUESTION;
            case Remove _, RemoveLast _, RemoveAfter _, Move _, MoveToEdge _, Swap _, DropCheck _, LoginByHand _, Rename _ -> Effect.AT_ONCE;
            case Build _, Change _, Insert _, Expect _, Duplicate _, ReplaceValue _, Several _, Unclear _ -> Effect.BY_THE_BUILDER;
            case ShowYou _, DoneShowing _ -> Effect.SHOWING;
            case Undo _, Redo _ -> Effect.HISTORY;
            case Yes _, No _ -> Effect.ANSWER;
        };
    }

    /** What the test should do (next): the model finds the steps. */
    record Build(String request) implements ChatCommand {
        @Override
        public Said said() { return Said.asIs(request); }
    }

    /** Steps removed, by their numbers: in ascending order, each once. */
    record Remove(List<Integer> numbers) implements ChatCommand {

        public Remove {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to remove");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        /** One step removed: what the page's Delete button asks. */
        public Remove(int number) { this(List.of(number)); }

        /** "remove step 5", "remove steps 5 to 8". */
        @Override
        public Said said() { return Said.of("command.remove", named(numbers)); }
    }

    /** The last {@code count} steps removed. */
    record RemoveLast(int count) implements ChatCommand {
        @Override
        public Said said() { return Said.count("command.removeLast", count); }
    }

    /** Every step after step {@code number} removed. */
    record RemoveAfter(int number) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.removeAfter", number); }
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
        public Said said() { return Said.of(before ? "command.moveBefore" : "command.moveAfter", named(numbers), target); }
    }

    /** Steps put at the start of the test's steps — after its login —, or at their end, in their order. */
    record MoveToEdge(List<Integer> numbers, boolean start) implements ChatCommand {

        public MoveToEdge {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to move");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        @Override
        public Said said() { return Said.of(start ? "command.moveToStart" : "command.moveToEnd", named(numbers)); }
    }

    /** Two steps, each put where the other was. */
    record Swap(int first, int second) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.swap", first, second); }
    }

    /**
     * Steps for what the user says, inserted just before step {@code number}, or just after it — {@link #START}: before
     * every step, after the login —; the model finds them there, and the steps after them are played again.
     */
    record Insert(int number, boolean before, String request) implements ChatCommand {

        /** Where the test's own steps start: after opening the site and the login. */
        public static final int START = 0;

        @Override
        public Said said() {
            return number == START ? Said.of("command.insertAtStart", request) : Said.of(before ? "command.insertBefore" : "command.insertAfter", number, request);
        }
    }

    /**
     * Step {@code number}'s expected result found again for what the user says it should check: the model finds the
     * check on the page as the step leaves it, and it replaces the one the step had, once it holds.
     */
    record Expect(int number, String request) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.expect", number, request); }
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
        public Said said() { return Said.count("command.dropCheck", numbers.size(), ChatCommand.numbers(numbers)); }
    }

    /** Steps done again right after the last of them, in their order, each with its check: in ascending order, each once. */
    record Duplicate(List<Integer> numbers) implements ChatCommand {

        public Duplicate {
            if (numbers == null || numbers.isEmpty()) throw new IllegalArgumentException("no step to duplicate");
            numbers = List.copyOf(new TreeSet<>(numbers));
        }

        @Override
        public Said said() { return Said.of("command.duplicate", named(numbers)); }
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
        public Said said() { return Said.of("command.replaceValue", from, to); }
    }

    /**
     * Several checks or changes, each of a step of its own, read by the model from one sentence — "add a check after
     * every step" —: done one after another, undone as one. Never typed: its words are its edits'.
     */
    record Several(List<ChatCommand> edits) implements ChatCommand {

        public Several {
            if (edits == null || edits.size() < 2) throw new IllegalArgumentException("several edits, not " + edits);
            Set<Integer> steps = new HashSet<>();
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
         * Each edit's words, joined by ";"; or said once for checks that all ask the same: "steps 2 to 7 should each
         * check: what the step did".
         */
        @Override
        public Said said() {
            List<String> asked = edits.stream().map(edit -> edit instanceof Expect expect ? expect.request() : null).distinct().toList();
            if (asked.size() == 1 && asked.getFirst() != null) {
                List<Integer> numbers = edits.stream().map(edit -> ((Expect) edit).number()).sorted().toList();
                return Said.of("command.eachCheck", named(numbers), asked.getFirst());
            }
            return Said.joined("; ", edits.stream().map(ChatCommand::said).toList());
        }
    }

    /** The test's steps said in the chat, as the list shows them: nothing changes. */
    record ShowSteps() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.showSteps"); }
    }

    /** What step {@code number} does, and what it checks, said in the chat: nothing changes. */
    record Explain(int number) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.explain", number); }
    }

    /** Small talk — "hello", "thanks!", "what can you do?" —, answered in the chat: nothing changes. */
    record Talk(String message, Said answer) implements ChatCommand {
        @Override
        public Said said() { return Said.asIs(message); }
    }

    /**
     * A question about the site or about JTests, asked in the chat's "Ask a question": answered from the page open, the
     * site's map and the user guide, nothing changed. Never read from words: the mode the user chose says it.
     */
    record Ask(String question) implements ChatCommand {
        @Override
        public Said said() { return Said.asIs(question); }
    }

    /** "Let me show you": the user shows in the window what the test does next, each action a step of it. */
    record ShowYou() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.showYou"); }
    }

    /** "Done": the user has shown what the test does; the test is then played to see its steps work. */
    record DoneShowing() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.doneShowing"); }
    }

    /** The test's login done by hand from now on: the test pauses there for a person to log in. */
    record LoginByHand() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.loginByHand"); }
    }

    /** Step {@code number} explained otherwise: what it does, for the person. */
    record Rename(int number, String caption) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.rename", number, caption); }
    }

    /** Step {@code number} replaced by the action that does what the user says. */
    record Change(int number, String instruction) implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.change", number, instruction); }
    }

    /** The change JTests said back — a sentence it read with the model — done: "yes", "oui", "do it". */
    record Yes() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.yes"); }
    }

    /** The change JTests said back dropped: "no", "non", "cancel". */
    record No() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.no"); }
    }

    /** The last order that changed the test undone: its steps, login and words as they were before it. */
    record Undo() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.undo"); }
    }

    /** The last order undone done again. */
    record Redo() implements ChatCommand {
        @Override
        public Said said() { return Said.of("command.redo"); }
    }

    /**
     * A change of the steps JTests cannot read by itself — "delete the first 2 steps", "remove the steps about the
     * cart" —: never asked of the model as steps to add, which could only fail, or add a step nobody asked for. The
     * model reads it as one edit instead, said back for the user to say yes; when it reads none, the chat says what
     * JTests reads.
     */
    record Unclear(String message) implements ChatCommand {

        /** What JTests reads, for the user to say it so (chat.help). */
        public static final Said HELP = Said.of("chat.help");

        @Override
        public Said said() { return Said.asIs(message); }
    }

    /** Steps by their numbers, said in the chat's language: "step 5", "steps 5 to 8", "les étapes 2, 4 et 7". */
    static Said named(List<Integer> numbers) {
        return Said.count("steps.named", numbers.size(), numbers(numbers));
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

    /**
     * What the message asks, read by {@link ChatReader}: a simple change of the steps, small talk, a question, or what
     * the test should do next.
     */
    static ChatCommand read(String message) {
        return ChatReader.read(message);
    }
}
