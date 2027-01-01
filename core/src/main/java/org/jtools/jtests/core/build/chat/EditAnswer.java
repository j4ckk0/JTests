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
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;

import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.StepParser;

/**
 * A model's answer to {@link org.jtools.jtests.core.prompt.EditPrompt}, read as one of the chat's own commands, and
 * checked against the test as it is: an edit of the closed set, on steps the test has — never opening the site or the
 * login —, each field of its kind and length. "none" is no edit. What is read is only said back to the person: it is
 * done once they say yes, through the very checks a typed order goes through.
 */
public final class EditAnswer {

    /** The edits a model may answer with, as it is told them. */
    static final Set<String> EDITS = Set.of("remove", "move", "swap", "rename", "change", "insert", "check", "drop_check", "duplicate", "replace_value", "several", "none");
    /** The edits "several" may hold: those that keep every step where it is, each of a step of its own. */
    static final Set<String> SEVERAL = Set.of("check", "change");
    private static final int MAX_REQUEST = 500;

    private EditAnswer() {}

    /** The edit the answer names, on the test's steps numbered {@code first} to {@code last}: none when it says so. */
    public static Optional<ChatCommand> read(String answer, int first, int last) throws InvalidStepException {
        Map<?, ?> json;
        try {
            json = StepParser.jsonObjectIn(answer);
        } catch (InvalidStepException malformed) {
            // a small model may copy a pattern of the prompt as it is: it writes the edits out once told so
            throw new InvalidStepException(malformed.getMessage() + " Write every edit out in full, each with its own numbers.");
        }
        return Optional.ofNullable(edit(json, first, last, EDITS));
    }

    /** One edit of those {@code allowed}; null for "none". */
    private static ChatCommand edit(Map<?, ?> json, int first, int last, Set<String> allowed) throws InvalidStepException {
        if (!(json.get("edit") instanceof String edit) || !allowed.contains(edit)) {
            throw new InvalidStepException("The answer names no edit: \"edit\" is one of " + String.join(", ", allowed.stream().sorted().toList()) + ".");
        }
        if (last < first && !edit.equals("none") && !edit.equals("insert")) throw new InvalidStepException("The test has no step to edit: answer \"none\".");
        return switch (edit) {
            case "none" -> null;
            case "remove" -> new ChatCommand.Remove(steps(json, first, last));
            case "drop_check" -> new ChatCommand.DropCheck(steps(json, first, last));
            case "duplicate" -> new ChatCommand.Duplicate(steps(json, first, last));
            case "swap" -> {
                List<Integer> two = steps(json, first, last);
                if (two.size() != 2) throw new InvalidStepException("A swap names two different steps.");
                yield new ChatCommand.Swap(two.getFirst(), two.getLast());
            }
            case "move" -> {
                List<Integer> moved = steps(json, first, last);
                if (json.get("to") instanceof String to) {
                    if (!to.equals("start") && !to.equals("end")) throw new InvalidStepException("\"to\" is \"start\" or \"end\".");
                    yield new ChatCommand.MoveToEdge(moved, to.equals("start"));
                }
                boolean before = json.containsKey("before");
                int target = number(json, before ? "before" : "after", first, last);
                yield new ChatCommand.Move(moved, target, before);
            }
            case "rename" -> new ChatCommand.Rename(number(json, "step", first, last), text(json, "caption", StepParser.MAX_CAPTION));
            case "change" -> new ChatCommand.Change(number(json, "step", first, last), text(json, "request", MAX_REQUEST));
            case "check" -> new ChatCommand.Expect(number(json, "step", first, last), text(json, "request", MAX_REQUEST));
            case "insert" -> {
                String request = text(json, "request", MAX_REQUEST);
                if ("start".equals(json.get("at")) || last < first) yield new ChatCommand.Insert(ChatCommand.Insert.START, true, request);
                boolean before = json.containsKey("before");
                Object where = json.get(before ? "before" : "after");
                // after opening the site, or after the login: before every step of the test's own
                if (!before && where instanceof Number number && integer(number) > 0 && integer(number) < first) {
                    yield new ChatCommand.Insert(ChatCommand.Insert.START, true, request);
                }
                yield new ChatCommand.Insert(number(json, before ? "before" : "after", first, last), before, request);
            }
            case "replace_value" -> {
                String from = text(json, "from", MAX_REQUEST);
                if (!(json.get("to") instanceof String to) || to.length() > MAX_REQUEST) throw new InvalidStepException("The edit needs \"to\", the new value.");
                if (from.equals(to.strip())) throw new InvalidStepException("\"from\" and \"to\" are the same value.");
                yield new ChatCommand.ReplaceValue(from, to.strip());
            }
            case "several" -> {
                if (!(json.get("edits") instanceof List<?> list) || list.size() < 2) {
                    throw new InvalidStepException("\"several\" holds a list of two edits or more in \"edits\".");
                }
                if (list.size() > last - first + 1) throw new InvalidStepException("\"edits\" holds more edits than the test has steps.");
                List<ChatCommand> edits = new ArrayList<>();
                Set<Integer> steps = new HashSet<>();
                for (Object each : list) {
                    if (!(each instanceof Map<?, ?> one)) throw new InvalidStepException("Each of \"edits\" is an edit object.");
                    ChatCommand read = edit(one, first, last, SEVERAL);
                    int step = read instanceof ChatCommand.Expect expect ? expect.number() : ((ChatCommand.Change) read).number();
                    if (!steps.add(step)) throw new InvalidStepException("Step " + step + " is edited twice: one edit per step.");
                    edits.add(read);
                }
                yield new ChatCommand.Several(edits);
            }
            default -> throw new IllegalStateException(edit);
        };
    }

    /** The step numbers of "steps", each once, in ascending order: each one of the test's own. */
    private static List<Integer> steps(Map<?, ?> json, int first, int last) throws InvalidStepException {
        Object listed = json.get("steps");
        if (listed instanceof Number one) listed = List.of(one);
        if (!(listed instanceof List<?> list) || list.isEmpty()) throw new InvalidStepException("\"steps\" is a list of step numbers, such as [5, 6].");
        if (list.size() > last - first + 1) throw new InvalidStepException("\"steps\" names more steps than the test has.");
        List<Integer> numbers = new ArrayList<>();
        for (Object each : list) numbers.add(checked(each, "steps", first, last));
        return List.copyOf(new TreeSet<>(numbers));
    }

    private static int number(Map<?, ?> json, String field, int first, int last) throws InvalidStepException {
        return checked(json.get(field), field, first, last);
    }

    /** A step number of the test's own: a whole number from {@code first} to {@code last}. */
    private static int checked(Object value, String field, int first, int last) throws InvalidStepException {
        if (!(value instanceof Number number) || integer(number) == Integer.MIN_VALUE) {
            throw new InvalidStepException("\"" + field + "\" needs step numbers, such as 3.");
        }
        int step = integer(number);
        if (step < first || step > last) {
            throw new InvalidStepException("There is no step " + step + " to edit: the test's steps are " + first + " to " + last
                    + (first > 2 ? "; steps 1 to " + (first - 1) + " are fixed." : "; step 1 is fixed.")
                    + " Find each step the sentence names in the list, by its words, and take the number written before them.");
        }
        return step;
    }

    /** The number as a whole one; {@link Integer#MIN_VALUE} when it is not. */
    private static int integer(Number number) {
        double value = number.doubleValue();
        return value == Math.rint(value) && Math.abs(value) < 100_000 ? (int) value : Integer.MIN_VALUE;
    }

    private static String text(Map<?, ?> json, String field, int max) throws InvalidStepException {
        if (!(json.get(field) instanceof String text) || text.isBlank()) throw new InvalidStepException("The edit needs \"" + field + "\".");
        if (text.length() > max) throw new InvalidStepException("\"" + field + "\" is too long: " + max + " characters at most.");
        return text.strip();
    }
}
