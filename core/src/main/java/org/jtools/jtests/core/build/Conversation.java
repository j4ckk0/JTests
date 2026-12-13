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
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.BuildSession.TestToSave;
import org.jtools.jtests.core.build.ChatEntry.Kind;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * The chat's messages about the test worked on, taken in order. A simple change of the steps — "remove step 3", "move
 * step 4 before step 2", a step explained otherwise, the login by hand — is done and saved at once; the page's step
 * buttons send it as a command ({@link #take(ChatCommand)}), which the chat shows as the words it stands for. Steps to
 * add, or a step changed in words, are the builder's ({@link TestBuilder}), on a thread of its own, one message at a
 * time: the page reads the state meanwhile, a message sent then is enqueued and taken once the builder has finished, and Stop
 * cuts its wait short and drops the enqueued ones. A message the builder could not do for want of the site's login
 * ({@link LoginMissingException}) is kept, and said again once the login is given. Each order that changed the test
 * can be undone, and done again ({@link ChangeHistory}): "undo", "redo". A change of the steps JTests cannot read by
 * itself is read by the model as one edit, said back, and done only on a yes ({@link ChatCommand.Yes}); "no", "undo"
 * or any other message drops it. Every change of the session's state is the
 * session's, under its lock; whether the conversation is at work is read without it.
 */
public final class Conversation {

    /** What the builder says when the user stopped it. */
    static final String STOPPED = "Stopped.";
    private static final Logger LOG = Logger.getLogger(Conversation.class.getName());

    private final BuildSession session;
    private final Consumer<TestToSave> keep;
    private final BiFunction<TestToSave, List<PlanEdit>, TestPlan> edit;
    private final Function<String, Credentials> logins;
    private final Consumer<String> refuseItself;

    /** Whether the builder is at work on a message: set as it starts under the session's lock, read and unset without it. */
    private volatile boolean working;
    /** Whether the messages enqueued are being taken, once the builder has finished: the page still reads the state again meanwhile. */
    private volatile boolean draining;
    /** The builder's job, a new one each time it is set to work: Stop asks it to stop, and cuts its wait short. */
    private volatile StoppableWork job = new StoppableWork(STOPPED);
    /** The user's messages sent while the builder works, in order, each with what it asks: taken once it has finished. */
    private final Queue<Enqueued> queued = new ConcurrentLinkedQueue<>();
    /**
     * The order that stopped for want of the site's login, with its words: taken again once it is given, as it was —
     * never read again from its words, which may not read back as it (several edits) —; null when none waits.
     */
    private volatile Enqueued waitingForLogin;
    /** The order being taken, with its words: what waits for the login when the builder stops for want of it. */
    private volatile Enqueued taking;
    /** A change JTests read with the model and said back, and the test as it was then: done on a yes; null when none waits. */
    private volatile Proposal proposed;
    /**
     * A sentence that may be a change of the test's steps or steps to add, and the test as it was then: the chat asked
     * which; taken as the user answers, dropped by any other message. Null when none waits.
     */
    private volatile Choice choosing;
    /** The orders that changed the test worked on, to undo and redo. */
    private final ChangeHistory history = new ChangeHistory();

    /**
     * The conversation about the session's test. {@code keep} saves the test as it stands; {@code edit} saves it, then
     * edits its saved steps and gives its plan as saved now; {@code logins} gives the login given this session for a
     * site, by its id, none without one; {@code refuseItself} refuses an address that is this JTests itself, whose
     * page a test must not act on.
     */
    public Conversation(BuildSession session, Consumer<TestToSave> keep, BiFunction<TestToSave, List<PlanEdit>, TestPlan> edit,
                        Function<String, Credentials> logins, Consumer<String> refuseItself) {
        this.session = session;
        this.keep = keep;
        this.edit = edit;
        this.logins = logins;
        this.refuseItself = refuseItself;
        session.attach(this);
    }

    /**
     * A message of the chat about the test worked on: enqueued while the builder works; a simple change of the steps
     * done at once; a step changed in words, or what the test should do next, given to the builder, which says in
     * the chat what it does. Every change is saved.
     */
    public BuildState take(String message) {
        if (message == null || message.isBlank()) throw new JTestsException("Say what the test should do.");
        return take(ChatCommand.read(message), message);
    }

    /**
     * A change of the steps the page's buttons ask — or any command — taken as the message the user would have typed
     * for it ({@link ChatCommand#said}): the same checks, the same lines in the chat, and nothing read back from words.
     */
    public BuildState take(ChatCommand command) {
        return take(command, command.said());
    }

    /** What the user asked, and the words the chat shows for it: what they typed, or what they would have typed. */
    private BuildState take(ChatCommand command, String message) {
        return take(command, message, false);
    }

    /**
     * {@code chosen}: the user said what the sentence is — a change of the steps, or steps to add —, which the chat is
     * then not to ask again.
     */
    private BuildState take(ChatCommand command, String message, boolean chosen) {
        BuildState state = session.state();
        if (state.testName().isEmpty()) throw new JTestsException("Choose a test, or create one, first.");
        refuseItself.accept(state.url());
        if (working) return enqueue(command, message.strip());
        taking = new Enqueued(command, message, null, chosen);
        // a change said back waits for its answer: any other message drops it — a question about the steps does not
        Proposal waiting = proposed;
        boolean question = command instanceof ChatCommand.ShowSteps || command instanceof ChatCommand.Explain;
        if (!question) proposed = null;
        Choice choice = choosing;
        if (!question) choosing = null;
        if (choice != null && !question) {
            Boolean change = Choice.answer(message);
            if (change != null) return chosen(choice, change, message);
            session.addToChat(Kind.INFO, "Your sentence “" + choice.sentence() + "” is dropped: nothing done.");
        }
        if (command instanceof ChatCommand.Yes) return confirm(waiting, message);
        if (command instanceof ChatCommand.No || (waiting != null && command instanceof ChatCommand.Undo)) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, waiting == null ? "Nothing waits for an answer: say what the test should do, or a change of its steps."
                    : "Nothing changed: the change I read is dropped.");
        }
        if (waiting != null && !question) session.addToChat(Kind.INFO, "The change I read, “" + waiting.command().said() + "”, is dropped: nothing done.");
        // the test before the order, to undo it: the builder's orders are kept once it has finished, the others at once
        TestPlan before = session.planNow();
        BuildState done = switch (command) {
            case ChatCommand.Undo undo -> undo(message);
            case ChatCommand.Redo redo -> redo(message);
            case ChatCommand.Build build when !chosen && Choice.mayBeAChange(build.request(), state.steps()) -> {
                choosing = new Choice(build.request(), before);
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, "Is that a change of the test's steps, or steps to add after them? Say “change” or “add”.");
            }
            case ChatCommand.Build build -> build(build.request(), siteLogin(), before);
            case ChatCommand.Change change -> changeStep(message, indexOf(state, change.number()), change.instruction(), siteLogin(), before);
            case ChatCommand.Insert insert -> insert(state, message, insert, before);
            case ChatCommand.Remove remove -> removeSteps(state, message, remove.numbers());
            case ChatCommand.RemoveLast last -> removeSteps(state, message, lastSteps(state, last.count()));
            case ChatCommand.RemoveAfter after -> removeSteps(state, message, stepsAfter(state, after.number()));
            case ChatCommand.Expect expect -> {
                int index = indexOf(state, expect.number());
                if (state.steps().get(index).action().action().isCheck()) {
                    throw new JTestsException("Step " + expect.number() + " is a check itself: change it, or insert a check after it.");
                }
                yield runBuilder(message, builder -> builder.expectAt(index, expect.request(), siteLogin()), before);
            }
            case ChatCommand.DropCheck drop -> dropChecks(state, message, drop.numbers());
            case ChatCommand.Duplicate duplicate -> {
                List<Integer> indexes = duplicate.numbers().stream().map(number -> indexOf(state, number)).toList();
                yield runBuilder(message, builder -> builder.duplicate(indexes, siteLogin()), before);
            }
            case ChatCommand.ReplaceValue replace -> runBuilder(message, builder -> builder.replaceValue(replace.from(), replace.to(), siteLogin()), before);
            case ChatCommand.Several several -> {
                List<TestBuilder.StepEdit> edits = new ArrayList<>();
                for (ChatCommand edit : several.edits()) {
                    String refused = refusal(state, edit);
                    if (refused != null) throw new JTestsException(capitalized(refused));
                    edits.add(new TestBuilder.StepEdit(indexOf(state, stepOf(edit)), edit));
                }
                yield runBuilder(message, builder -> builder.several(edits, siteLogin()), before);
            }
            case ChatCommand.ShowSteps show -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, session.scrub(stepsShown(state)));
            }
            case ChatCommand.Explain explain -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, session.scrub(explained(state, explain.number())));
            }
            // never asked of the model as steps to add: it reads one edit, said back, done on a yes
            case ChatCommand.Unclear unclear -> runBuilder(message, builder -> builder.translate(message, read -> propose(read, message)), before);
            case ChatCommand.Yes yes -> throw new IllegalStateException("taken above");
            case ChatCommand.No no -> throw new IllegalStateException("taken above");
            case ChatCommand.LoginByHand byHand -> loginByHand(message);
            case ChatCommand.Rename rename -> {
                int index = indexOf(state, rename.number());
                List<PlanEdit> edits = new ArrayList<>(edits(state));
                PlanEdit was = edits.get(index);
                edits.set(index, new PlanEdit(was.from(), rename.caption(), was.keepExpected()));
                yield editInChat(message, edits, "Step " + rename.number() + " now reads: " + rename.caption());
            }
            case ChatCommand.Move move -> {
                List<PlanEdit> all = edits(state);
                List<PlanEdit> moved = move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList();
                PlanEdit target = all.get(indexOf(state, move.target()));
                if (moved.contains(target)) {
                    if (moved.size() > 1) throw new JTestsException("Step " + move.target() + " is one of the steps moved: move them before or after another step.");
                    yield editInChat(message, all, "Step " + move.target() + " stays where it is.");
                }
                List<PlanEdit> edits = new ArrayList<>(all);
                edits.removeAll(moved);
                edits.addAll(edits.indexOf(target) + (move.before() ? 0 : 1), moved);
                yield editInChat(message, edits, capitalized(ChatCommand.described(move.numbers())) + " moved " + (move.before() ? "before" : "after")
                        + " step " + move.target() + ": the steps are numbered again.");
            }
            case ChatCommand.MoveToEdge move -> {
                List<PlanEdit> all = edits(state);
                List<PlanEdit> moved = move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList();
                List<PlanEdit> edits = new ArrayList<>(all);
                edits.removeAll(moved);
                edits.addAll(move.start() ? 0 : edits.size(), moved);
                yield editInChat(message, edits, capitalized(ChatCommand.described(move.numbers())) + " moved to the " + (move.start() ? "start" : "end")
                        + ": the steps are numbered again.");
            }
            case ChatCommand.Swap swap -> {
                int first = indexOf(state, swap.first()), second = indexOf(state, swap.second());
                if (first == second) throw new JTestsException("Step " + swap.first() + " is swapped with itself: name two steps.");
                List<PlanEdit> edits = new ArrayList<>(edits(state));
                java.util.Collections.swap(edits, first, second);
                yield editInChat(message, edits, "Steps " + swap.first() + " and " + swap.second() + " swapped: each is where the other was.");
            }
        };
        // the builder's orders are kept once it has finished; the others now
        if (!(command instanceof ChatCommand.Undo || command instanceof ChatCommand.Redo || byTheBuilder(command))) {
            history.record(before, session.planNow(), message);
        }
        return done;
    }

    /** Whether the builder does that order, on its thread: what the model finds — steps added, changed or inserted. */
    private static boolean byTheBuilder(ChatCommand command) {
        return command instanceof ChatCommand.Build || command instanceof ChatCommand.Change || command instanceof ChatCommand.Insert
                || command instanceof ChatCommand.Expect || command instanceof ChatCommand.Unclear
                || command instanceof ChatCommand.Duplicate || command instanceof ChatCommand.ReplaceValue || command instanceof ChatCommand.Several;
    }

    /** Those steps removed, in one edit: every one checked first — the login, or a step there is not, refuses them all. */
    private BuildState removeSteps(BuildState state, String message, List<Integer> numbers) {
        List<Integer> indexes = numbers.stream().map(number -> indexOf(state, number)).toList();
        List<PlanEdit> all = edits(state);
        List<PlanEdit> edits = new ArrayList<>(all);
        indexes.forEach(index -> edits.remove(all.get(index)));
        String captions = indexes.stream().map(index -> state.steps().get(index).action().caption().replaceAll("[.\\s]+$", ""))
                .collect(Collectors.joining("; "));
        boolean stepsAfter = indexes.getLast() < all.size() - 1;
        return editInChat(message, edits, capitalized(ChatCommand.described(numbers)) + " removed: " + captions
                + (!stepsAfter ? "." : indexes.size() == 1 ? ". The steps after it are numbered one less." : ". The steps after them are numbered again."));
    }

    /** The expected results of those steps dropped, in one edit: those that have none are said, and refuse it when none has. */
    private BuildState dropChecks(BuildState state, String message, List<Integer> numbers) {
        List<Integer> indexes = numbers.stream().map(number -> indexOf(state, number)).toList();
        List<Integer> without = numbers.stream().filter(number -> state.steps().get(indexOf(state, number)).expected() == null).toList();
        if (without.size() == numbers.size()) {
            throw new JTestsException(capitalized(ChatCommand.described(numbers)) + (numbers.size() == 1 ? " has" : " have")
                    + " no expected result to drop.");
        }
        List<PlanEdit> edits = new ArrayList<>(edits(state));
        for (int index : indexes) {
            PlanEdit was = edits.get(index);
            edits.set(index, new PlanEdit(was.from(), was.caption(), false));
        }
        List<Integer> dropped = numbers.stream().filter(number -> !without.contains(number)).toList();
        String droppedChecks = dropped.stream().map(number -> state.steps().get(indexOf(state, number)).expected().caption()
                .replaceAll("[.\\s]+$", "")).collect(Collectors.joining("; "));
        return editInChat(message, edits, capitalized(ChatCommand.described(dropped)) + (dropped.size() == 1 ? " no longer checks its result: "
                : " no longer check their results: ") + droppedChecks + "."
                + (without.isEmpty() ? "" : " " + capitalized(ChatCommand.described(without)) + " had none."));
    }

    /** The numbers of the test's last {@code count} steps: refused when it has fewer. */
    private static List<Integer> lastSteps(BuildState state, int count) {
        int size = state.steps().size();
        if (size == 0) throw new JTestsException("The test has no step yet.");
        if (count < 1 || count > size) {
            throw new JTestsException("The test has " + size + " step" + (size == 1 ? "" : "s") + " of its own, not " + count
                    + ": they are " + range(state) + ".");
        }
        int last = state.firstStepNumber() + size - 1;
        return IntStream.rangeClosed(last - count + 1, last).boxed().toList();
    }

    /** The numbers of the steps after step {@code number}: after opening the site or the login, every step. */
    private static List<Integer> stepsAfter(BuildState state, int number) {
        int first = state.firstStepNumber(), last = first + state.steps().size() - 1;
        if (state.steps().isEmpty()) throw new JTestsException("The test has no step yet.");
        if (number >= first) indexOf(state, number);
        if (number >= last) throw new JTestsException("There is no step after step " + number + ": it is the last.");
        return IntStream.rangeClosed(Math.max(number + 1, first), last).boxed().toList();
    }

    /**
     * Steps for what the user says, inserted where they said: the builder takes the browser there, the model finds
     * them, and the steps after them are played again. At the end, or in a test with no step yet, it is what the test
     * should do next.
     */
    private BuildState insert(BuildState state, String message, ChatCommand.Insert insert, TestPlan before) {
        if (state.steps().isEmpty()) return runBuilder(message, builder -> builder.build(insert.request(), siteLogin()), before);
        int index;
        if (insert.number() == ChatCommand.Insert.START || (!insert.before() && insert.number() < state.firstStepNumber())) index = 0;
        else index = indexOf(state, insert.number()) + (insert.before() ? 0 : 1);
        if (index == state.steps().size()) return runBuilder(message, builder -> builder.build(insert.request(), siteLogin()), before);
        return runBuilder(message, builder -> builder.insertSteps(index, insert.request(), siteLogin()), before);
    }

    /** "Steps 5 to 8", from "steps 5 to 8". */
    private static String capitalized(String text) {
        return Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    /** "2 to 5", the test's own steps. */
    private static String range(BuildState state) {
        int first = state.firstStepNumber();
        return state.steps().size() == 1 ? "step " + first : "steps " + first + " to " + (first + state.steps().size() - 1);
    }

    /** The test's steps, one a line, as the list numbers them: opening the site, the login, then each with its check. */
    private static String stepsShown(BuildState state) {
        StringBuilder lines = new StringBuilder("The test's steps:");
        for (int number = TestPlan.OPEN_STEP; number < state.firstStepNumber() + state.steps().size(); number++) {
            lines.append('\n').append(number).append(". ").append(oneStep(state, number));
        }
        if (state.steps().isEmpty()) lines.append("\nNo step of its own yet: say what the test should do.");
        return lines.toString();
    }

    /** What step {@code number} does, and what it checks: refused for a step there is not. */
    private static String explained(BuildState state, int number) {
        if (number > TestPlan.OPEN_STEP && number < state.firstStepNumber() || number == TestPlan.OPEN_STEP) {
            return "Step " + number + " " + Character.toLowerCase(oneStep(state, number).charAt(0)) + oneStep(state, number).substring(1);
        }
        indexOf(state, number);
        return "Step " + number + ": " + oneStep(state, number);
    }

    /** One step as the chat says it: its explanation, what it does on the page, its check. */
    private static String oneStep(BuildState state, int number) {
        if (number == TestPlan.OPEN_STEP) return "Opens the site: " + state.url();
        if (number < state.firstStepNumber()) {
            return state.login() != null && state.login().byHand() ? "Logs in by hand: the test pauses there for a person to log in."
                    : "Logs in with the site's login form.";
        }
        org.jtools.jtests.core.plan.PlanStep step = state.steps().get(number - state.firstStepNumber());
        return step.action().caption().replaceAll("[.\\s]+$", "") + " (" + step.action().describe() + ")"
                + (step.expected() == null ? "" : "; it checks: " + step.expected().caption().replaceAll("[.\\s]+$", "")
                + " (" + step.expected().describe() + ")") + ".";
    }

    /** The sentence the user said what it is of: taken as that, while the test is as it was when the chat asked. */
    private BuildState chosen(Choice choice, boolean change, String message) {
        if (!choice.plan().equals(session.planNow())) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.PROBLEM, "The test changed since I asked: nothing done. Say it again.");
        }
        return take(change ? new ChatCommand.Unclear(choice.sentence()) : new ChatCommand.Build(choice.sentence()), choice.sentence(), true);
    }

    /**
     * A sentence that may be a change of the test's steps or steps to add — "look for Foundation instead of Dune",
     * "after opening my loans, check that Dune is listed", "mets la recherche à la fin" —, and the test as it was when
     * the chat asked which.
     */
    record Choice(String sentence, TestPlan plan) {

        /** A verb that moves something — not "move to the top of the page" —, then where to: the start, the end. */
        private static final java.util.regex.Pattern TO_AN_EDGE = java.util.regex.Pattern.compile("(?U)^(?:move|put|mets|mettre|d[ée]plac\\w*)\\s+"
                + "(?!(?:to|on|onto|into|in|at|through|down|up|back|vers|dans|sur|en)(?!\\p{L}))[^\\n]*?(?<!\\p{L})(?:(?:to|at)\\s+the\\s+(?:end|start|beginning|top|bottom)"
                + "|[àa]\\s+la\\s+fin|au\\s+d[ée]but|en\\s+premier|en\\s+dernier)(?!\\p{L})");
        /** What a sentence would replace: the words after "instead of", to the end of the clause. */
        private static final java.util.regex.Pattern INSTEAD = java.util.regex.Pattern.compile("(?U)(?<!\\p{L})(?:instead\\s+of|rather\\s+than|au\\s+lieu\\s+de"
                + "|[àa]\\s+la\\s+place\\s+de)\\s+([^,.;:\\n]+)");
        /** "don't check the sent folder": a check dropped, or a box left unticked — what it names, to the clause's end. */
        private static final java.util.regex.Pattern DONT_CHECK = java.util.regex.Pattern.compile("(?U)^(?:don't|dont|do\\s+not)\\s+check\\s+"
                + "(?!that(?!\\p{L})|whether(?!\\p{L}))([^,.;:\\n]+)");
        /** What a sentence would be done after: "after opening my loans, …", to the comma — never the login, step 2. */
        private static final java.util.regex.Pattern AFTER_DOING = java.util.regex.Pattern.compile("(?U)^(?:after|before|apr[eè]s|avant)\\s+"
                + "(?!(?:logging|signing)\\s+(?:in|on)(?!\\p{L})|s'[eê]tre\\s+connect|(?:d')?avoir\\s+connect)(\\p{L}+ing(?!\\p{L})[^,.;:\\n]*"
                + "|(?:avoir|d'avoir)\\s+[^,.;:\\n]+)");
        private static final java.util.regex.Pattern CHANGE = java.util.regex.Pattern.compile("(?U)(?:change|a\\s+change|change\\s+(?:it|them|the\\s+steps)"
                + "|edit|modify|changer|modifier|modifie|une\\s+modification)\\s*[.!]*");
        private static final java.util.regex.Pattern ADD = java.util.regex.Pattern.compile("(?U)(?:add|add\\s+(?:it|them|steps|new\\s+steps)|new\\s+steps?"
                + "|ajouter|ajoute|ajoute-les|de\\s+nouvelles\\s+[ée]tapes|nouvelles?\\s+[ée]tapes?)\\s*[.!]*");

        /**
         * Whether a sentence read as steps to add may be a change of the steps it has: something moved to an edge
         * of the test, a step's own words after "instead of", a check not wanted — "don't check the sent folder", which
         * may be a box left unticked too — or a step done after — "after opening my loans, …" — whose words are those
         * of a step of the test. Never on a test with no step of its own yet, nor for several
         * steps asked at once.
         */
        static boolean mayBeAChange(String sentence, List<org.jtools.jtests.core.plan.PlanStep> steps) {
            if (steps.isEmpty() || ChatCommand.stepsAsked(sentence).size() > 1) return false;
            String lower = sentence.strip().toLowerCase(java.util.Locale.ROOT).replace('’', '\'');
            if (TO_AN_EDGE.matcher(lower).find()) return true;
            java.util.regex.Matcher instead = INSTEAD.matcher(lower);
            if (instead.find() && StepWords.namesAStep(instead.group(1), steps, 1)) return true;
            java.util.regex.Matcher noCheck = DONT_CHECK.matcher(lower);
            if (noCheck.find() && StepWords.namesAStep(noCheck.group(1), steps, 2)) return true;
            java.util.regex.Matcher after = AFTER_DOING.matcher(lower);
            return after.find() && StepWords.namesAStep(after.group(1), steps, 2);
        }

        /** True for a change, false for steps to add, null for any other answer. */
        static Boolean answer(String message) {
            String lower = message.strip().toLowerCase(java.util.Locale.ROOT);
            if (CHANGE.matcher(lower).matches()) return true;
            if (ADD.matcher(lower).matches()) return false;
            return null;
        }
    }

    /** A change read with the model, waiting for the user's yes, and the test it was read on. */
    private record Proposal(ChatCommand command, TestPlan plan) {}

    /**
     * The edit the model read, said back with the steps it touches, for the user to say yes: refused at once when it
     * could not be done — the steps checked as the test is now —, and doubted when it is another kind of edit than the
     * sentence's verb asks (EditKind), on the other side of the step the sentence places it before or after, or
     * when a step it names has none of the user's words while others have (StepWords). Called on the builder's thread.
     */
    private void propose(ChatCommand read, String sentence) {
        BuildState state = session.state();
        ChatCommand command = withoutWhatCannotBeDone(state, read);
        if (command == null) {
            session.addToChat(Kind.PROBLEM, "I read: “" + read.said() + "”, but none of it can be done: "
                    + refusal(state, ((ChatCommand.Several) read).edits().getFirst()) + " " + ChatCommand.Unclear.HELP);
            return;
        }
        String refused = refusal(state, command);
        if (refused != null) {
            session.addToChat(Kind.PROBLEM, "I read: “" + command.said() + "”, but " + refused + " " + ChatCommand.Unclear.HELP);
            return;
        }
        proposed = new Proposal(command, session.planNow());
        List<Integer> named = command instanceof ChatCommand.ReplaceValue ? List.of() : new ArrayList<>(named(state, command));
        if (command instanceof ChatCommand.Insert insert && insert.number() != ChatCommand.Insert.START) named.add(insert.number());
        // another kind of edit than the verb asks first: the steps' words then say nothing more
        String doubt = EditKind.doubt(sentence, command);
        if (doubt.isEmpty()) doubt = StepWords.placeDoubt(sentence, state.steps(), state.firstStepNumber(), command);
        if (doubt.isEmpty()) doubt = StepWords.doubt(sentence, state.steps(), state.firstStepNumber(), named);
        session.addToChat(Kind.INFO, "I read: “" + command.said() + "”" + touched(state, command) + "." + (doubt.isEmpty() ? "" : " " + doubt)
                + " Do it? Say “yes”, or “no”.");
    }

    /**
     * Several edits without those that cannot be done — a check of a step that is a check itself —: what is left, one
     * edit alone when one is; null when none is. Any other edit as it is.
     */
    private static ChatCommand withoutWhatCannotBeDone(BuildState state, ChatCommand command) {
        if (!(command instanceof ChatCommand.Several several)) return command;
        List<ChatCommand> left = several.edits().stream().filter(edit -> refusal(state, edit) == null).toList();
        return left.isEmpty() ? null : left.size() == 1 ? left.getFirst() : new ChatCommand.Several(left);
    }

    /** The step a check or a change is of. */
    private static int stepOf(ChatCommand edit) {
        return switch (edit) {
            case ChatCommand.Expect expect -> expect.number();
            case ChatCommand.Change change -> change.number();
            default -> throw new IllegalArgumentException(String.valueOf(edit));
        };
    }

    /** The numbers of the steps that type, choose or check that value, or say it. */
    private static List<Integer> stepsWith(BuildState state, String value) {
        List<Integer> numbers = new ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) {
            org.jtools.jtests.core.plan.PlanStep step = state.steps().get(i);
            boolean changes = !BuildSession.replaced(step.action(), value, value + "\u0000").equals(step.action())
                    || step.expected() != null && !BuildSession.replaced(step.expected(), value, value + "\u0000").equals(step.expected());
            if (changes) numbers.add(state.firstStepNumber() + i);
        }
        return numbers;
    }

    /** Why that edit cannot be done on the test as it is, the steps it names all there: null when it can. */
    private static String refusal(BuildState state, ChatCommand command) {
        return switch (command) {
            case ChatCommand.DropCheck drop when drop.numbers().stream().allMatch(number -> step(state, number).expected() == null) ->
                    (drop.numbers().size() == 1 ? "that step has" : "those steps have") + " no check to drop.";
            case ChatCommand.Expect expect when step(state, expect.number()).action().action().isCheck() ->
                    "step " + expect.number() + " is a check itself.";
            case ChatCommand.Move move when move.numbers().size() > 1 && move.numbers().contains(move.target()) ->
                    "step " + move.target() + " is one of the steps moved.";
            case ChatCommand.ReplaceValue replace when stepsWith(state, replace.from()).isEmpty() ->
                    "no step types, chooses or checks “" + replace.from() + "”.";
            default -> null;
        };
    }

    /** " (Open the cart; Check the cart)": the explanations of the steps an edit touches, empty for one that adds a step. */
    private static String touched(BuildState state, ChatCommand command) {
        List<Integer> numbers = named(state, command);
        if (numbers.isEmpty()) return "";
        java.util.Set<Integer> checked = new java.util.HashSet<>();
        if (command instanceof ChatCommand.Expect expect) checked.add(expect.number());
        if (command instanceof ChatCommand.Several several) {
            several.edits().stream().filter(ChatCommand.Expect.class::isInstance).forEach(edit -> checked.add(((ChatCommand.Expect) edit).number()));
        }
        return numbers.stream().map(number -> {
            org.jtools.jtests.core.plan.PlanStep step = step(state, number);
            String replaced = checked.contains(number) && step.expected() != null
                    ? " — its check “" + step.expected().caption().replaceAll("[.\\s]+$", "") + "” replaced" : "";
            return "step " + number + ": " + step.action().caption().replaceAll("[.\\s]+$", "") + replaced;
        }).collect(Collectors.joining("; ", " (", ")"));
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
            case ChatCommand.Several several -> several.edits().stream().map(Conversation::stepOf).toList();
            default -> List.of();
        };
    }

    private static org.jtools.jtests.core.plan.PlanStep step(BuildState state, int number) {
        return state.steps().get(indexOf(state, number));
    }

    /**
     * The change said back done, as if the user had typed it — its words in the chat, its checks, its undo —, while
     * the test is as it was when it was read; else said again.
     */
    private BuildState confirm(Proposal waiting, String message) {
        if (waiting == null) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, "Nothing waits for a yes: say what the test should do, or a change of its steps.");
        }
        if (!waiting.plan().equals(session.planNow())) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.PROBLEM, "The test changed since I read that: nothing done. Say the change again.");
        }
        return take(waiting.command(), waiting.command().said());
    }

    /** The last order that changed the test undone: the test saved, and shown, as it was before it. */
    private BuildState undo(String message) {
        session.addToChat(Kind.USER, message);
        Optional<ChangeHistory.Change> last = history.toUndo(session.planNow());
        if (last.isEmpty()) return session.addToChat(Kind.INFO, "Nothing to undo: the chat changed nothing of this test since it was opened. The order that began a new test is not undone: remove its steps instead.");
        String refused = restore(last.get().before());
        if (refused != null) return session.addToChat(Kind.PROBLEM, refused);
        history.undid(last.get());
        return session.addToChat(Kind.DONE, "Undone: " + last.get().said() + ". Say “redo” to do it again.");
    }

    /** The last order undone done again: the test saved, and shown, as that order had left it. */
    private BuildState redo(String message) {
        session.addToChat(Kind.USER, message);
        Optional<ChangeHistory.Change> last = history.toRedo(session.planNow());
        if (last.isEmpty()) return session.addToChat(Kind.INFO, "Nothing to redo: “redo” does again what “undo” undid, until the test changes otherwise.");
        String refused = restore(last.get().after());
        if (refused != null) return session.addToChat(Kind.PROBLEM, refused);
        history.redid(last.get());
        return session.addToChat(Kind.DONE, "Redone: " + last.get().said() + ".");
    }

    /** The test saved and shown as that plan says: null when done, else why it was refused, the test kept as it was. */
    private String restore(TestPlan plan) {
        try {
            keep.accept(new TestToSave(session.testSiteId(), plan));
        } catch (JTestsException refused) {
            return refused.getMessage();
        }
        session.showRestoredPlan(plan);
        return null;
    }

    /**
     * Stops the builder at once: the model's answer, or the browser's steps, it waits for are given up; the messages
     * enqueued are dropped. Never waits for the builder.
     */
    public BuildState stop() {
        StoppableWork now = job;
        if (working && !now.stopAsked()) session.addToChatAtOnce(Kind.INFO, "Stopping…");
        now.stop();
        proposed = null;
        choosing = null;
        if (!queued.isEmpty()) {
            queued.clear();
            session.addToChatAtOnce(Kind.INFO, "Your enqueued messages are dropped.");
        }
        return session.withTheChatNow();
    }

    /**
     * The site's login was just given: the message that stopped for want of it, when the session's test is on that
     * site, is taken again, as if it had just been said.
     */
    public void loginGiven(String siteId) {
        if (!session.testSiteId().equals(siteId) || working) return;
        Enqueued waiting = waitingForLogin;
        waitingForLogin = null;
        if (waiting == null) return;
        session.addToChat(Kind.INFO, "The login is given: JTests goes on with your message.");
        try {
            take(waiting.command(), waiting.message(), waiting.chosen());
        } catch (JTestsException refused) {
            session.addToChat(Kind.of(refused), refused.getMessage());
        }
    }

    /** Refuses what must wait for the builder: another message's work, a change of test, a demo. */
    void refuseWhileWorking() {
        if (working) throw new JTestsException("JTests is still working on your last request: wait, or stop it.");
    }

    /** Whether the conversation is at work — the builder on a message, or the enqueued ones being taken: the state says so. */
    boolean isBusy() { return working || draining; }

    /**
     * The message that waited for the site's login forgotten, and the orders to undo: the session works on another
     * test, its chat begun again.
     */
    void forgetTheWaiting() {
        waitingForLogin = null;
        proposed = null;
        choosing = null;
        history.forget();
    }

    /** What the user asked added to the test, on the builder's thread: see {@link TestBuilder#build}. */
    private BuildState build(String request, Credentials siteLogin, TestPlan before) {
        return runBuilder(request, builder -> builder.build(request, siteLogin), before);
    }

    /** The test's step of that index changed as the user said, on the builder's thread: see {@link TestBuilder#changeStep}. */
    private BuildState changeStep(String said, int index, String instruction, Credentials siteLogin, TestPlan before) {
        return runBuilder(said, builder -> builder.changeStep(index, instruction, siteLogin), before);
    }

    /**
     * The user's words in the conversation, then the builder's task on a thread of its own, with a new job for Stop;
     * once it has finished, the order is kept to undo — the test {@code before} it, and as it left it, stopped or not
     * —, then the messages enqueued meanwhile are taken. A message refused for want of the site's login is kept, to
     * say again once it is given.
     */
    private BuildState runBuilder(String said, Consumer<TestBuilder> task, TestPlan before) {
        StoppableWork now = new StoppableWork(STOPPED);
        Enqueued asked = taking != null && taking.message().equals(said) ? taking : new Enqueued(ChatCommand.read(said), said, null);
        session.handToTheBuilder(said, () -> {
            working = true;
            job = now;
            waitingForLogin = null;
        });
        Thread.ofVirtual().name("test-builder").start(() -> {
            try {
                task.accept(new TestBuilder(session, now, keep));
            } catch (LoginMissingException missing) {
                // the builder said why in the chat already
                waitingForLogin = asked;
            } catch (RuntimeException unexpected) {
                LOG.log(Level.WARNING, "the builder stopped", unexpected);
                session.addToChat(Kind.PROBLEM, "Something went wrong: " + unexpected.getMessage());
            } finally {
                history.record(before, session.planNow(), said);
                draining = true;
                working = false;
                try {
                    takeTheEnqueued();
                } finally {
                    draining = false;
                    session.publishAgain();
                }
            }
        });
        return session.state();
    }

    /** A message enqueued: what it asks, and the words the chat shows for it. */
    private record Enqueued(ChatCommand command, String message, Proposal answering, boolean chosen) {

        Enqueued(ChatCommand command, String message, Proposal answering) {
            this(command, message, answering, false);
        }
    }

    /**
     * A message sent while the builder works: said in the conversation as enqueued, and taken once it has finished.
     * Never waits for the builder.
     */
    private BuildState enqueue(ChatCommand command, String message) {
        queued.add(new Enqueued(command, message, proposed));
        return session.addToChatAtOnce(Kind.QUEUED, "Enqueued: " + session.scrub(message));
    }

    /** The messages enqueued while the builder worked, taken in order, until one sets it to work again. */
    private void takeTheEnqueued() {
        for (Enqueued next = queued.poll(); next != null; next = queued.poll()) {
            try {
                boolean answer = next.command() instanceof ChatCommand.Yes || next.command() instanceof ChatCommand.No;
                if (answer && next.answering() != proposed) {
                    // sent before the change it would answer was said back: it answers nothing
                    session.addToChat(Kind.USER, next.message());
                    session.addToChat(Kind.INFO, "That “" + next.message() + "” came before the change I read: nothing done. Read it, then answer.");
                    continue;
                }
                // typed while the builder worked, ahead of what it would answer: taken as it was sent, never asked about
                take(next.command(), next.message(), true);
            } catch (JTestsException refused) {
                session.addToChat(Kind.of(refused), refused.getMessage());
            }
            if (working) return;
        }
    }

    /**
     * The test's login done by hand from now on — a site with a captcha, a code by text message —: JTests' login steps
     * dropped, the test pausing there, in a window, for a person to log in.
     */
    private BuildState loginByHand(String message) {
        refuseWhileWorking();
        session.addToChat(Kind.USER, message);
        BuildState state = session.state();
        if (state.steps().isEmpty()) return session.addToChat(Kind.PROBLEM, "The test has no step yet: say first what it should do.");
        if (state.login() != null && state.login().byHand()) return session.addToChat(Kind.INFO, "The login is already by hand.");
        TestToSave current = session.testToSave();
        TestPlan plan = current.test();
        TestPlan byHand = plan.withLoginByHand();
        try {
            keep.accept(new TestToSave(current.siteId(), byHand));
        } catch (JTestsException refused) {
            return session.addToChat(Kind.PROBLEM, refused.getMessage());
        }
        session.showEditedPlan(byHand, IntStream.range(0, plan.steps().size()).boxed().toList());
        return session.addToChat(Kind.DONE, "Step " + TestPlan.LOGIN_STEP + " is now a login by hand: the test pauses there, "
                + "in a browser window, for a person to log in. Run it with its window shown.");
    }

    /** A simple change the chat asked, done and saved at once, and said in the conversation. */
    private BuildState editInChat(String message, List<PlanEdit> edits, String done) {
        refuseWhileWorking();
        session.addToChat(Kind.USER, message);
        try {
            TestPlan saved = edit.apply(session.testToSave(), edits);
            session.showEditedPlan(saved, edits.stream().map(PlanEdit::from).toList());
        } catch (JTestsException refused) {
            return session.addToChat(Kind.PROBLEM, refused.getMessage());
        }
        return session.addToChat(Kind.DONE, done);
    }

    /** The test's steps as they are, for an edit. */
    private static List<PlanEdit> edits(BuildState state) {
        List<PlanEdit> edits = new ArrayList<>();
        for (int i = 0; i < state.steps().size(); i++) {
            edits.add(new PlanEdit(i, state.steps().get(i).action().caption(), state.steps().get(i).expected() != null));
        }
        return edits;
    }

    /** The index, in the test's steps, of the step the user numbered; refused for the login and for a step there is not. */
    private static int indexOf(BuildState state, int number) {
        if (number == TestPlan.OPEN_STEP) throw new JTestsException("Step 1 opens the site: it stays, at the site's address.");
        if (state.login() != null && number == TestPlan.LOGIN_STEP) {
            throw new JTestsException("Step " + number + " is the login: select it to see how it logs in, or say “log in by hand”.");
        }
        int index = number - state.firstStepNumber();
        if (index < 0 || index >= state.steps().size()) {
            throw new JTestsException(state.steps().isEmpty() ? "The test has no step yet." : "There is no step " + number + ": the steps are "
                    + state.firstStepNumber() + " to " + (state.firstStepNumber() + state.steps().size() - 1) + ".");
        }
        return index;
    }

    /** The login given this session for the site of the test worked on; none without one. */
    private Credentials siteLogin() {
        String siteId = session.testSiteId();
        return siteId.isEmpty() ? Credentials.none() : logins.apply(siteId);
    }
}
