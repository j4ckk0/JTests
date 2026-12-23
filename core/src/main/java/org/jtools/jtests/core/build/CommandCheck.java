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
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.build.ChatEntry.Kind;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.EditKind;
import org.jtools.jtests.core.build.chat.QuotedText;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.PlanEdits;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.ValueReplacement;

/**
 * An edit of the steps checked against the test as it is, nothing changed: the steps it names there, or why it cannot
 * be done, and the line that says it back for a yes. Steps are numbered as the chat numbers them.
 */
final class CommandCheck {

    /** What parts the read-back's lines: the conversation shows a line break as one. */
    private static final String LINE = "\n";
    /** A step of the list the read-back makes of several. */
    private static final String ITEM = "• ";

    private CommandCheck() {}

    /** "step 3", "steps 3 to 5": the test's own steps. */
    static Said range(BuildState state) {
        int first = state.firstStepNumber();
        return state.steps().size() == 1 ? ChatCommand.named(List.of(first))
                : Said.count("steps.named", state.steps().size(), Said.of("numbers.range", first, first + state.steps().size() - 1));
    }

    /**
     * What the chat says of an edit read: {@code proposed}, the edit said back for a yes, null when refused; whether
     * it is doubted; the line itself.
     */
    record ReadBack(ChatCommand proposed, boolean doubted, Kind kind, Said said) {}

    /** The conversation's line, when it proposes an edit the model read in that sentence, on the test as it is: nothing changed. */
    static ReadBack readBack(BuildState state, ChatCommand read, String sentence) {
        ChatCommand command = withoutWhatCannotBeDone(state, withoutInstead(QuotedText.kept(sentence, read, state.steps())));
        if (command == null) {
            return new ReadBack(null, false, Kind.PROBLEM, Said.of("chat.readNoneDoable", read.said(),
                    refusal(state, ((ChatCommand.Several) read).edits().getFirst()), ChatCommand.Unclear.HELP));
        }
        // "move the servings step after step 9": the step it goes next to looked up as the steps moved are
        if (command instanceof ChatCommand.Move move) indexOf(state, move.target());
        Said refused = refusal(state, command);
        if (refused != null) return new ReadBack(null, false, Kind.PROBLEM, Said.of("chat.readButRefused", command.said(), refused, ChatCommand.Unclear.HELP));
        List<Integer> named = command instanceof ChatCommand.ReplaceValue ? List.of() : new ArrayList<>(named(state, command));
        if (command instanceof ChatCommand.Insert insert && insert.number() != ChatCommand.Insert.START) named.add(insert.number());
        // another kind of edit than the verb asks first: the steps' words then say nothing more
        Said doubt = EditKind.doubt(sentence, command);
        if (doubt.isEmpty()) doubt = EditKind.placeDoubt(sentence, command, state.firstStepNumber(), state.firstStepNumber() + state.steps().size() - 1);
        if (doubt.isEmpty()) doubt = StepNumbering.leftOut(sentence, stepsRead(state, command));
        if (doubt.isEmpty()) doubt = StepNumbering.leftOutByWords(sentence, state.steps(), state.firstStepNumber(), stepsRead(state, command));
        if (doubt.isEmpty()) doubt = StepNumbering.fromTheEnd(sentence, state.steps().size(), state.firstStepNumber(), command, stepsRead(state, command));
        if (doubt.isEmpty()) doubt = QuotedText.lost(sentence, command, state.steps());
        if (doubt.isEmpty()) doubt = StepWords.nameNotSaid(sentence, command);
        if (doubt.isEmpty()) doubt = StepWords.repeatsAStep(state.steps(), state.firstStepNumber(), command);
        if (doubt.isEmpty()) doubt = StepWords.placeDoubt(sentence, state.steps(), state.firstStepNumber(), command);
        if (doubt.isEmpty()) doubt = StepWords.doubt(sentence, state.steps(), state.firstStepNumber(), named);
        if (doubt.isEmpty() && state.login() != null) doubt = StepWords.loginDoubt(sentence, TestPlan.LOGIN_STEP, stepsRead(state, command));
        if (doubt.isEmpty()) doubt = StepWords.noneHasThem(sentence, state.steps(), command);
        List<Said> touched = touched(state, command);
        // one step said in the line; several listed under it, one a line
        Said readBack = switch (touched.size()) {
            case 0 -> Said.of("chat.read", command.said());
            case 1 -> Said.of("chat.readTouching", command.said(), touched.getFirst());
            default -> Said.joined(LINE, Stream.concat(Stream.of(Said.of("chat.read", command.said())),
                    touched.stream().map(step -> Said.joined("", List.of(Said.asIs(ITEM), step)))).toList());
        };
        // the edit read, the doubt, the question: each a paragraph of its own
        return new ReadBack(command, !doubt.isEmpty(), Kind.INFO, doubt.isEmpty() ? Said.joined(LINE, List.of(readBack, Said.of("chat.doIt")))
                : Said.joined(LINE, List.of(readBack, doubt, Said.of("chat.doIt"))));
    }

    /**
     * Several edits without those that cannot be done — a check of a step that is a check itself —: what is left, one
     * edit alone when one is; null when none is. Checks dropped, only from the steps that have one. Any other edit as it is.
     */
    /** "instead", "à la place" (of the old value) closing a step's new words: the sentence's, not what the step does. */
    private static final Pattern INSTEAD = Pattern.compile("(?iU)[\\s,;]+(?:instead(?:\\s+of(?:\\s+\\S+){1,3})?|rather\\s+than(?:\\s+\\S+){1,3}"
            + "|[aà]\\s+la\\s+place(?:\\s+(?:de|du|des|d['’])\\s*\\S+(?:\\s+\\S+){0,2})?|plut[oô]t(?:\\s+que(?:\\s+\\S+){1,3})?)[\\s.!]*$");

    /** The edit read, its new step's words without the "instead" the sentence says them with. */
    static ChatCommand withoutInstead(ChatCommand command) {
        return switch (command) {
            case ChatCommand.Change change -> new ChatCommand.Change(change.number(), withoutInstead(change.instruction()));
            case ChatCommand.Insert insert -> new ChatCommand.Insert(insert.number(), insert.before(), withoutInstead(insert.request()));
            case ChatCommand.Several several -> new ChatCommand.Several(several.edits().stream().map(CommandCheck::withoutInstead).toList());
            case null, default -> command;
        };
    }

    private static String withoutInstead(String words) {
        if (words == null) return null;
        String without = INSTEAD.matcher(words).replaceFirst("");
        return without.isBlank() ? words : without;
    }

    private static ChatCommand withoutWhatCannotBeDone(BuildState state, ChatCommand command) {
        // "no step should check anything" read as every step's check dropped: those that have one
        if (command instanceof ChatCommand.DropCheck drop) {
            List<Integer> checked = drop.numbers().stream().filter(number -> number >= state.firstStepNumber()
                    && number < state.firstStepNumber() + state.steps().size() && step(state, number).expected() != null).toList();
            return checked.isEmpty() || checked.size() == drop.numbers().size() ? command : new ChatCommand.DropCheck(checked);
        }
        if (!(command instanceof ChatCommand.Several several)) return command;
        List<ChatCommand> left = several.edits().stream().filter(edit -> refusal(state, edit) == null).toList();
        return left.isEmpty() ? null : left.size() == 1 ? left.getFirst() : new ChatCommand.Several(left);
    }

    /** The step a check or a change is of. */
    static int stepOf(ChatCommand edit) {
        return switch (edit) {
            case ChatCommand.Expect expect -> expect.number();
            case ChatCommand.Change change -> change.number();
            default -> throw new IllegalArgumentException(String.valueOf(edit));
        };
    }

    /** The numbers of the steps that type, choose or check that value: never one whose caption alone says it. */
    private static List<Integer> stepsWith(BuildState state, String value) {
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) {
            PlanStep step = state.steps().get(i);
            boolean changes = holds(step.action(), value) || step.expected() != null && holds(step.expected(), value);
            if (changes) numbers.add(state.firstStepNumber() + i);
        }
        return numbers;
    }

    /** Whether a step types, chooses or checks that value: what a replacement changes besides its caption. */
    private static boolean holds(BrowserStep step, String value) {
        BrowserStep replaced = ValueReplacement.replaced(step, value, value + "\u0000");
        return !Objects.equals(replaced.value(), step.value()) || !Objects.equals(replaced.target(), step.target());
    }

    /** Why that edit cannot be done on the test as it is, the steps it names all there, said after “but”: null when it can. */
    static Said refusal(BuildState state, ChatCommand command) {
        return refusal(state, command, false);
    }

    /** The same, said as a sentence of its own when {@code alone}. */
    static Said refusal(BuildState state, ChatCommand command, boolean alone) {
        return switch (command) {
            case ChatCommand.DropCheck drop when drop.numbers().stream().allMatch(number -> step(state, number).expected() == null) ->
                    Said.count(alone ? "refusalStart.noCheckToDrop" : "refusal.noCheckToDrop", drop.numbers().size());
            case ChatCommand.Expect expect when step(state, expect.number()).action().action().isCheck() ->
                    Said.of(alone ? "refusalStart.isCheck" : "refusal.isCheck", expect.number());
            case ChatCommand.Move move when move.numbers().size() > 1 && move.numbers().contains(move.target()) ->
                    Said.of(alone ? "refusalStart.targetMoved" : "refusal.targetMoved", move.target());
            case ChatCommand.Move move when changesNothing(state, move) ->
                    Said.count(alone ? "refusalStart.alreadyThere" : "refusal.alreadyThere", move.numbers().size(), ChatCommand.numbers(move.numbers()));
            case ChatCommand.MoveToEdge move when changesNothing(state, move) ->
                    Said.count(alone ? "refusalStart.alreadyThere" : "refusal.alreadyThere", move.numbers().size(), ChatCommand.numbers(move.numbers()));
            // "rename step 8: Pay with the saved card", its name already: a small model said the caption back
            case ChatCommand.Rename rename when sameCaption(step(state, rename.number()).action().caption(), rename.caption()) ->
                    Said.of(alone ? "refusalStart.alreadyNamed" : "refusal.alreadyNamed", rename.number());
            case ChatCommand.ReplaceValue replace when stepsWith(state, replace.from()).isEmpty() ->
                    Said.of(alone ? "refusalStart.valueNotFound" : "refusal.valueNotFound", replace.from());
            default -> null;
        };
    }

    /** Whether two captions are the same, their case and their end aside. */
    private static boolean sameCaption(String one, String other) {
        return one.replaceAll("[.\\s]+$", "").equalsIgnoreCase(other.replaceAll("[.\\s]+$", "").strip());
    }

    /** "step 3: Open the cart", "step 4: Check the cart": the steps an edit touches, none for one that adds a step. */
    private static List<Said> touched(BuildState state, ChatCommand command) {
        List<Integer> numbers = named(state, command);
        Set<Integer> checked = new HashSet<>();
        if (command instanceof ChatCommand.Expect expect) checked.add(expect.number());
        if (command instanceof ChatCommand.Several several) {
            several.edits().stream().filter(ChatCommand.Expect.class::isInstance).forEach(edit -> checked.add(((ChatCommand.Expect) edit).number()));
        }
        return numbers.stream().map(number -> {
            PlanStep step = step(state, number);
            String caption = step.action().caption().replaceAll("[.\\s]+$", "");
            return checked.contains(number) && step.expected() != null
                    ? Said.of("chat.touchedStepCheck", number, caption, step.expected().caption().replaceAll("[.\\s]+$", ""))
                    : Said.of("chat.touchedStep", number, caption);
        }).toList();
    }

    /** The numbers of the steps an edit touches: none for one that only adds a step. */
    private static List<Integer> named(BuildState state, ChatCommand command) {
        return switch (command) {
            case ChatCommand.Remove remove -> remove.numbers();
            case ChatCommand.DropCheck drop -> drop.numbers();
            case ChatCommand.Duplicate duplicate -> duplicate.numbers();
            case ChatCommand.Move move -> move.numbers();
            case ChatCommand.MoveToEdge move -> move.numbers();
            case ChatCommand.Swap swap -> List.of(swap.first(), swap.second());
            case ChatCommand.Rename rename -> List.of(rename.number());
            case ChatCommand.Change change -> List.of(change.number());
            case ChatCommand.Expect expect -> List.of(expect.number());
            case ChatCommand.ReplaceValue replace -> stepsWith(state, replace.from());
            case ChatCommand.Several several -> several.edits().stream().map(CommandCheck::stepOf).toList();
            default -> List.of();
        };
    }

    private static PlanStep step(BuildState state, int number) {
        return state.steps().get(indexOf(state, number));
    }

    /**
     * Whether a move leaves the steps as they are — "move step 3 before step 4" — : a model reading the steps' order
     * may answer one, and a yes would then do nothing. A step out of the test is said by the range check, not here.
     */
    private static boolean changesNothing(BuildState state, ChatCommand command) {
        List<PlanEdit> all = new ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) all.add(new PlanEdit(i, "", false));
        try {
            return switch (command) {
                case ChatCommand.Move move -> {
                    List<PlanEdit> moved = move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList();
                    PlanEdit target = all.get(indexOf(state, move.target()));
                    yield moved.contains(target) ? moved.size() == 1 : PlanEdits.moved(all, moved, target, move.before()).equals(all);
                }
                case ChatCommand.MoveToEdge move ->
                        PlanEdits.movedToEdge(all, move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList(), move.start()).equals(all);
                default -> false;
            };
        } catch (JTestsException outOfTheTest) {
            return false;
        }
    }

    /** The steps an edit reads: those it acts on, where it puts them, and either side of where it inserts. */
    private static Set<Integer> stepsRead(BuildState state, ChatCommand command) {
        Set<Integer> read = new TreeSet<>();
        switch (command) {
            case ChatCommand.Several several -> several.edits().forEach(edit -> read.addAll(stepsRead(state, edit)));
            case ChatCommand.Move move -> {
                read.addAll(move.numbers());
                read.add(move.target());
            }
            case ChatCommand.Insert insert when insert.number() != ChatCommand.Insert.START -> {
                read.add(insert.number());
                read.add(insert.before() ? insert.number() - 1 : insert.number() + 1);
            }
            default -> read.addAll(named(state, command));
        }
        return read;
    }

    /** The index, in the test's steps, of the step the user numbered; refused for opening the site, the login, and a step there is not. */
    static int indexOf(BuildState state, int number) {
        if (number == TestPlan.OPEN_STEP) throw new JTestsException(Said.of("chat.stepOneOpens"));
        if (state.login() != null && number == TestPlan.LOGIN_STEP) throw new JTestsException(Said.of("chat.stepIsLogin", number));
        int index = number - state.firstStepNumber();
        if (index < 0 || index >= state.steps().size()) {
            throw new JTestsException(state.steps().isEmpty() ? Said.of("chat.noStepYet")
                    : Said.of("chat.noSuchStep", number, range(state)));
        }
        return index;
    }
}
