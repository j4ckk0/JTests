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

import static org.jtools.jtests.core.build.CommandCheck.indexOf;
import static org.jtools.jtests.core.build.CommandCheck.range;
import static org.jtools.jtests.core.build.CommandCheck.readBack;
import static org.jtools.jtests.core.build.CommandCheck.refusal;
import static org.jtools.jtests.core.build.CommandCheck.stepOf;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.BuildSession.TestToSave;
import org.jtools.jtests.core.build.ChatEntry.Kind;
import org.jtools.jtests.core.build.CommandCheck.ReadBack;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.ChangeOrAdd;
import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.build.chat.Questions;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.build.chat.StepWords;
import org.jtools.jtests.core.plan.PlanEdit;
import org.jtools.jtests.core.plan.PlanEdits;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;

/**
 * The chat's messages about the test worked on, taken in order. A simple change of the steps ("remove step 3") is done
 * and saved at once; steps to add, or a step changed in words, go to the {@link TestBuilder} on a thread of its own,
 * one message at a time: a message sent meanwhile is enqueued, and Stop drops the enqueued ones. A message stopped for
 * want of the site's login is said again once it is given. A change JTests cannot read itself is read by the model,
 * said back, and done only on a yes. Every change of the session's state is the session's, under its lock; whether the
 * conversation is at work is read without it.
 */
public final class Conversation {

    /** What the builder says when the user stopped it. */
    static final String STOPPED = "Stopped.";
    private static final Logger LOG = Logger.getLogger(Conversation.class.getName());

    /**
     * An easter egg: a message that starts with "Jacko a dit" gets a laugh, said as it is in either language, and
     * nothing else — no test needed, no model asked, nothing done, a change read back still waiting for its answer.
     */
    private static final Pattern JACKO_SAID = Pattern.compile("(?isU)\\s*jacko\\s+a\\s+dit(?!\\p{L}).*");
    private static final Said LAUGH = Said.asIs("Haha ! Super drôle !");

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
     * The step the chat asked the user about — an element with none of their words, a page it went to that looks wrong,
     * a check kept that fails — while messages were waiting: they wait for the answer, never built on a step the user
     * may take back. 0 for none.
     */
    private volatile int heldFor;
    /**
     * The order that stopped for want of the site's login, with its words: taken again once it is given, as it was —
     * never read again from its words, which may not read back as it (several edits) —; null when none waits.
     */
    private volatile Enqueued waitingForLogin;
    /** The test before the user began showing what it does: one undo takes the whole showing back. */
    private volatile TestPlan beforeShowing;
    /** The steps the user has shown since "let me show you": a new test has no plan before them to count from. */
    private final AtomicInteger stepsShown = new AtomicInteger();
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
        return take(message, ChatMode.BUILD);
    }

    /**
     * A message of the chat in the mode the user chose: {@link ChatMode#BUILD} as {@link #take(String)} says; in
     * {@link ChatMode#ASK}, a question answered, nothing changed — a question about the steps as in Build, any other
     * one from the page open, the site's map and the user guide —, and a message that asks for a change offered to
     * Build, never done.
     */
    public BuildState take(String message, ChatMode mode) {
        if (message == null || message.isBlank()) throw new JTestsException(Said.of("chat.sayWhat"));
        if (JACKO_SAID.matcher(message).matches()) return answered(message, LAUGH);
        ChatCommand command = ChatCommand.read(message);
        // small talk is answered at once: before a test is chosen, while the builder works
        if (command instanceof ChatCommand.Talk talk) return answered(message, talk.answer());
        if (mode == ChatMode.ASK) return asked(message, command);
        return take(command, Said.asIs(message));
    }

    /** A message said in "Ask a question": answered if it is a question, else offered to Build. */
    private BuildState asked(String message, ChatCommand command) {
        BuildState state = session.state();
        if (command instanceof ChatCommand.Unclear unclear) {
            command = StepNumbering.question(unclear.message(), state.steps(), state.firstStepNumber()).orElse(command);
        }
        if (command.effect() == ChatCommand.Effect.QUESTION) return take(command, Said.asIs(message));
        boolean words = command instanceof ChatCommand.Build || command instanceof ChatCommand.Unclear;
        if (words && !Questions.isOrder(message)) return take(new ChatCommand.Ask(message), Said.asIs(message));
        return offered(message, Said.of("ask.order"), new ChatEntry.Offer(ChatMode.BUILD, message, true));
    }

    /**
     * A message answered by itself, nothing else done: published now; while the builder works, at once, as a message
     * enqueued is, its next state carrying them.
     */
    private BuildState answered(String message, Said answer) {
        if (!working) {
            session.addToChat(Kind.USER, Said.asIs(message));
            return session.addToChat(Kind.INFO, answer);
        }
        session.addToChatAtOnce(Kind.USER, Said.asIs(message));
        return session.addToChatAtOnce(Kind.INFO, answer);
    }

    /** A message answered by an offer to take it in the other mode, nothing else done: published as {@link #answered} is. */
    private BuildState offered(String message, Said answer, ChatEntry.Offer offer) {
        if (!working) {
            session.addToChat(Kind.USER, Said.asIs(message));
            return session.addToChat(Kind.INFO, answer, offer);
        }
        session.addToChatAtOnce(Kind.USER, Said.asIs(message));
        return session.addToChatAtOnce(Kind.INFO, answer, offer);
    }

    /**
     * A change of the steps the page's buttons ask — or any command — taken as the message the user would have typed
     * for it ({@link ChatCommand#said}): the same checks, the same lines in the chat, and nothing read back from words.
     */
    public BuildState take(ChatCommand command) {
        return take(command, command.said());
    }

    /** Steps to add, as the program asks them — a proposal's actions —: never asked whether they change a step. */
    public BuildState takeAsSteps(ChatCommand.Build command) {
        return take(command, command.said(), true);
    }

    /** What the user asked, and the words the chat shows for it: what they typed, or what they would have typed. */
    private BuildState take(ChatCommand command, Said message) {
        return take(command, message, false);
    }

    /**
     * {@code chosen}: the user said what the sentence is — a change of the steps, or steps to add —, which the chat is
     * then not to ask again.
     */
    private BuildState take(ChatCommand command, Said message, boolean chosen) {
        BuildState state = session.state();
        if (state.testName().isEmpty()) throw new JTestsException(Said.of("chat.chooseTest"));
        refuseItself.accept(state.url());
        if (working) return enqueue(command, message);
        if (heldFor > 0 && command.effect() != ChatCommand.Effect.QUESTION) return answerTheHold(command, message, chosen);
        // steps found by the model need one: refused at once, before the site is opened and the test played
        if (needsTheModel(command)) session.requireModel();
        // "what does the borrow step check?": the step its words name explained, else the list shown
        if (command instanceof ChatCommand.Unclear unclear) {
            command = StepNumbering.question(unclear.message(), state.steps(), state.firstStepNumber()).orElse(command);
        }
        // while the user shows what to do, the window is theirs: only "done", "let me show you", questions and small talk
        ChatCommand.Effect effect = command.effect();
        if (session.isShowing() && effect != ChatCommand.Effect.QUESTION && effect != ChatCommand.Effect.SHOWING) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, Said.of("chat.showingSayDone"));
        }
        taking = new Enqueued(command, message, null, chosen);
        // a change said back waits for its answer: any other message drops it — a question about the steps does not
        Proposal waiting = proposed;
        boolean question = effect == ChatCommand.Effect.QUESTION;
        if (!question) proposed = null;
        Choice choice = choosing;
        if (!question) choosing = null;
        if (choice != null && !question) {
            Boolean change = ChangeOrAdd.answer(message.english());
            if (change != null) return chosen(choice, change, message);
            session.addToChat(Kind.INFO, Said.of("chat.sentenceDropped", choice.sentence()));
        }
        if (command instanceof ChatCommand.Yes) return confirm(waiting, message);
        if (command instanceof ChatCommand.No || (waiting != null && command instanceof ChatCommand.Undo)) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, waiting == null ? Said.of("chat.nothingWaits") : Said.of("chat.changeDropped"));
        }
        if (waiting != null && !question) session.addToChat(Kind.INFO, Said.of("chat.readChangeDropped", waiting.command().said()));
        // the test before the order, to undo it
        TestPlan before = session.planNow();
        BuildState done = switch (command) {
            case ChatCommand.Undo undo -> undo(message);
            case ChatCommand.ShowYou show when session.isShowing() -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, Said.of("chat.alreadyShowing"));
            }
            case ChatCommand.ShowYou show -> startShowing(message, before);
            case ChatCommand.DoneShowing over -> doneShowing(message);
            case ChatCommand.Redo redo -> redo(message);
            // a question about the site or JTests: never made steps of, offered to "Ask a question"
            case ChatCommand.Build build when Questions.isQuestion(build.request()) -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, Said.of("ask.inBuild"), new ChatEntry.Offer(ChatMode.ASK, build.request(), true));
            }
            case ChatCommand.Ask ask -> ask(message, ask.question());
            case ChatCommand.Build build when !chosen && ChangeOrAdd.mayBeAChange(build.request(), state.steps()) -> {
                choosing = new Choice(build.request(), before);
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, Said.of("chat.changeOrAdd"));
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
                    throw new JTestsException(Said.of("chat.isACheck", expect.number()));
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
                    if (refusal(state, edit) != null) throw new JTestsException(refusal(state, edit, true));
                    edits.add(new TestBuilder.StepEdit(indexOf(state, stepOf(edit)), edit));
                }
                yield runBuilder(message, builder -> builder.several(edits, siteLogin()), before);
            }
            case ChatCommand.ShowSteps show -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, stepsShown(state));
            }
            case ChatCommand.Talk talk -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, talk.answer());
            }
            case ChatCommand.Explain explain -> {
                session.addToChat(Kind.USER, message);
                yield session.addToChat(Kind.INFO, explained(state, explain.number()));
            }
            // never asked of the model as steps to add: it reads one edit, said back, done on a yes
            case ChatCommand.Unclear unclear -> runBuilder(message, builder -> builder.translate(message.english(), read -> propose(read, message.english())), before);
            case ChatCommand.Yes yes -> throw new IllegalStateException("taken above");
            case ChatCommand.No no -> throw new IllegalStateException("taken above");
            case ChatCommand.LoginByHand byHand -> loginByHand(message);
            case ChatCommand.Rename rename -> {
                List<PlanEdit> edits = PlanEdits.renamed(edits(state), indexOf(state, rename.number()), rename.caption());
                yield editInChat(message, edits, Said.of("chat.renamed", rename.number(), rename.caption()));
            }
            case ChatCommand.Move move -> {
                List<PlanEdit> all = edits(state);
                List<PlanEdit> moved = move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList();
                PlanEdit target = all.get(indexOf(state, move.target()));
                if (moved.contains(target)) {
                    if (moved.size() > 1) throw new JTestsException(Said.of("chat.targetMoved", move.target()));
                    yield editInChat(message, all, Said.of("chat.stays", move.target()));
                }
                List<PlanEdit> edits = PlanEdits.moved(all, moved, target, move.before());
                yield editInChat(message, edits, Said.count(move.before() ? "chat.movedBefore" : "chat.movedAfter", move.numbers().size(),
                        ChatCommand.numbers(move.numbers()), move.target()));
            }
            case ChatCommand.MoveToEdge move -> {
                List<PlanEdit> all = edits(state);
                List<PlanEdit> moved = move.numbers().stream().map(number -> all.get(indexOf(state, number))).toList();
                List<PlanEdit> edits = PlanEdits.movedToEdge(all, moved, move.start());
                yield editInChat(message, edits, Said.count(move.start() ? "chat.movedToStart" : "chat.movedToEnd", move.numbers().size(),
                        ChatCommand.numbers(move.numbers())));
            }
            case ChatCommand.Swap swap -> {
                int first = indexOf(state, swap.first()), second = indexOf(state, swap.second());
                if (first == second) throw new JTestsException(Said.of("chat.swapSelf", swap.first()));
                List<PlanEdit> edits = PlanEdits.swapped(edits(state), first, second);
                yield editInChat(message, edits, Said.of("chat.swapped", swap.first(), swap.second()));
            }
        };
        // the builder's orders are kept once it has finished; the others now
        if (effect == ChatCommand.Effect.AT_ONCE) {
            history.record(before, session.planNow(), message.scrubbed(session::scrub));
        }
        return done;
    }


    /** Those steps removed, in one edit: every one checked first — opening the site, the login, or a step there is not, refuses them all. */
    private BuildState removeSteps(BuildState state, Said message, List<Integer> numbers) {
        List<Integer> indexes = numbers.stream().map(number -> indexOf(state, number)).toList();
        List<PlanEdit> all = edits(state);
        List<PlanEdit> edits = new ArrayList<>(all);
        indexes.forEach(index -> edits.remove(all.get(index)));
        String captions = indexes.stream().map(index -> state.steps().get(index).action().caption().replaceAll("[.\\s]+$", ""))
                .collect(Collectors.joining("; "));
        boolean stepsAfter = indexes.getLast() < all.size() - 1;
        return editInChat(message, edits, Said.count(stepsAfter ? "chat.removedRenumbered" : "chat.removed", numbers.size(), ChatCommand.numbers(numbers), captions));
    }

    /** The expected results of those steps dropped, in one edit: those that have none are said, and refuse it when none has. */
    private BuildState dropChecks(BuildState state, Said message, List<Integer> numbers) {
        List<Integer> indexes = numbers.stream().map(number -> indexOf(state, number)).toList();
        List<Integer> without = numbers.stream().filter(number -> state.steps().get(indexOf(state, number)).expected() == null).toList();
        if (without.size() == numbers.size()) {
            throw new JTestsException(Said.count("chat.noResultToDrop", numbers.size(), ChatCommand.numbers(numbers)));
        }
        List<PlanEdit> edits = new ArrayList<>(edits(state));
        for (int index : indexes) {
            PlanEdit was = edits.get(index);
            edits.set(index, new PlanEdit(was.from(), was.caption(), false));
        }
        List<Integer> dropped = numbers.stream().filter(number -> !without.contains(number)).toList();
        String droppedChecks = dropped.stream().map(number -> state.steps().get(indexOf(state, number)).expected().caption()
                .replaceAll("[.\\s]+$", "")).collect(Collectors.joining("; "));
        Said done = Said.count("chat.checksDropped", dropped.size(), ChatCommand.numbers(dropped), droppedChecks);
        return editInChat(message, edits, without.isEmpty() ? done
                : Said.sentences(done, Said.count("chat.hadNone", without.size(), ChatCommand.numbers(without))));
    }

    /** The numbers of the test's last {@code count} steps: refused when it has fewer. */
    private static List<Integer> lastSteps(BuildState state, int count) {
        int size = state.steps().size();
        if (size == 0) throw new JTestsException(Said.of("chat.noStepYet"));
        if (count < 1 || count > size) throw new JTestsException(Said.count("chat.notSoMany", size, count, range(state)));
        int last = state.firstStepNumber() + size - 1;
        return IntStream.rangeClosed(last - count + 1, last).boxed().toList();
    }

    /** The numbers of the steps after step {@code number}: after opening the site or the login, every step. */
    private static List<Integer> stepsAfter(BuildState state, int number) {
        int first = state.firstStepNumber(), last = first + state.steps().size() - 1;
        if (state.steps().isEmpty()) throw new JTestsException(Said.of("chat.noStepYet"));
        if (number >= first) indexOf(state, number);
        if (number >= last) throw new JTestsException(Said.of("chat.noStepAfter", number));
        return IntStream.rangeClosed(Math.max(number + 1, first), last).boxed().toList();
    }

    /**
     * Steps for what the user says, inserted where they said: the builder takes the browser there, the model finds
     * them, and the steps after them are played again. At the end, or in a test with no step yet, it is what the test
     * should do next.
     */
    private BuildState insert(BuildState state, Said message, ChatCommand.Insert insert, TestPlan before) {
        if (state.steps().isEmpty()) return runBuilder(message, builder -> builder.build(insert.request(), siteLogin()), before);
        int index;
        if (insert.number() == ChatCommand.Insert.START || (!insert.before() && insert.number() < state.firstStepNumber())) index = 0;
        else index = indexOf(state, insert.number()) + (insert.before() ? 0 : 1);
        if (index == state.steps().size()) return runBuilder(message, builder -> builder.build(insert.request(), siteLogin()), before);
        return runBuilder(message, builder -> builder.insertSteps(index, insert.request(), siteLogin()), before);
    }

    /** The test's steps, one a line, as the list numbers them: opening the site, the login, then each with its check. */
    private static Said stepsShown(BuildState state) {
        List<Said> lines = new ArrayList<>();
        lines.add(Said.of("chat.stepsHeading"));
        for (int number = TestPlan.OPEN_STEP; number < state.firstStepNumber() + state.steps().size(); number++) {
            lines.add(Said.of("chat.stepLine", number, oneStep(state, number)));
        }
        if (state.steps().isEmpty()) lines.add(Said.of("chat.noOwnStep"));
        return Said.joined("\n", lines);
    }

    /** What step {@code number} does, and what it checks: refused for a step there is not. */
    private static Said explained(BuildState state, int number) {
        if (number == TestPlan.OPEN_STEP) return Said.of("chat.explainOpen", number, state.url());
        if (number < state.firstStepNumber()) {
            return Said.of(state.login() != null && state.login().byHand() ? "chat.explainLoginByHand" : "chat.explainLogin", number);
        }
        indexOf(state, number);
        return Said.of("chat.explainStep", number, oneStep(state, number));
    }

    /** One step as the chat says it: its explanation, what it does on the page, its check. */
    private static Said oneStep(BuildState state, int number) {
        if (number == TestPlan.OPEN_STEP) return Said.of("chat.opensSite", state.url());
        if (number < state.firstStepNumber()) {
            return Said.of(state.login() != null && state.login().byHand() ? "chat.logsInByHand" : "chat.logsIn");
        }
        PlanStep step = state.steps().get(number - state.firstStepNumber());
        String caption = step.action().caption().replaceAll("[.\\s]+$", "");
        return step.expected() == null ? Said.of("chat.oneStep", caption, step.action().describe())
                : Said.of("chat.oneStepChecks", caption, step.action().describe(), step.expected().caption().replaceAll("[.\\s]+$", ""),
                        step.expected().describe());
    }

    /** The sentence the user said what it is of: taken as that, while the test is as it was when the chat asked. */
    private BuildState chosen(Choice choice, boolean change, Said message) {
        if (!choice.plan().equals(session.planNow())) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.PROBLEM, Said.of("chat.changedSinceAsked"));
        }
        return take(change ? new ChatCommand.Unclear(choice.sentence()) : new ChatCommand.Build(choice.sentence()), Said.asIs(choice.sentence()), true);
    }

    /**
     * A sentence that may be a change of the test's steps or steps to add ("look for Foundation instead of Dune"), and
     * the test as it was when the chat asked which.
     */
    record Choice(String sentence, TestPlan plan) {}

    /** A change read with the model, waiting for the user's yes, and the test it was read on. */
    private record Proposal(ChatCommand command, TestPlan plan) {}

    /**
     * The edit the model read, said back with the steps it touches, for the user to say yes: refused at once when it
     * could not be done — the steps checked as the test is now —, and doubted when the sentence's own words disagree
     * with it ({@link CommandCheck#readBack}): another kind of edit than its verb asks, a step it leaves out, a step
     * named that has none of its words. Called on the builder's thread.
     */
    private void propose(ChatCommand read, String sentence) {
        ReadBack back = readBack(session.state(), read, sentence);
        if (back.proposed() != null) proposed = new Proposal(back.proposed(), session.planNow());
        session.addToChat(back.kind(), back.said());
    }

    /**
     * The change said back done, as if the user had typed it — its words in the chat, its checks, its undo —, while
     * the test is as it was when it was read; else said again.
     */
    private BuildState confirm(Proposal waiting, Said message) {
        if (waiting == null) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, Said.of("chat.nothingWaitsYes"));
        }
        if (!waiting.plan().equals(session.planNow())) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.PROBLEM, Said.of("chat.changedSinceRead"));
        }
        return take(waiting.command(), waiting.command().said());
    }

    /** The last order that changed the test undone: the test saved, and shown, as it was before it. */
    private BuildState undo(Said message) {
        session.addToChat(Kind.USER, message);
        Optional<ChangeHistory.Change> last = history.toUndo(session.planNow());
        if (last.isEmpty()) return session.addToChat(Kind.INFO, Said.of("chat.nothingToUndo"));
        Said refused = restore(last.get().before());
        if (refused != null) return session.addToChat(Kind.PROBLEM, refused);
        history.undid(last.get());
        return session.addToChat(Kind.DONE, Said.of("chat.undone", last.get().said()));
    }

    /** The last order undone done again: the test saved, and shown, as that order had left it. */
    private BuildState redo(Said message) {
        session.addToChat(Kind.USER, message);
        Optional<ChangeHistory.Change> last = history.toRedo(session.planNow());
        if (last.isEmpty()) return session.addToChat(Kind.INFO, Said.of("chat.nothingToRedo"));
        Said refused = restore(last.get().after());
        if (refused != null) return session.addToChat(Kind.PROBLEM, refused);
        history.redid(last.get());
        return session.addToChat(Kind.DONE, Said.of("chat.redone", last.get().said()));
    }

    /** The test saved and shown as that plan says: null when done, else why it was refused, the test kept as it was. */
    private Said restore(TestPlan plan) {
        try {
            keep.accept(new TestToSave(session.testSiteId(), plan));
        } catch (JTestsException refused) {
            return refused.said();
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
        if (working && !now.stopAsked()) session.addToChatAtOnce(Kind.INFO, Said.of("chat.stopping"));
        now.stop();
        proposed = null;
        choosing = null;
        heldFor = 0;
        if (!queued.isEmpty()) {
            queued.clear();
            session.addToChatAtOnce(Kind.INFO, Said.of("chat.enqueuedDropped"));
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
        session.addToChat(Kind.INFO, Said.of("chat.loginGiven"));
        try {
            take(waiting.command(), waiting.message(), waiting.chosen());
        } catch (JTestsException refused) {
            session.addToChat(Kind.of(refused), refused.said());
        }
    }

    /** Refuses what must wait for the builder: another message's work, a change of test, a demo. */
    void refuseWhileWorking() {
        if (working) throw new JTestsException(Said.of("chat.stillWorking"));
    }

    /** Whether the conversation is at work — the builder on a message, or the enqueued ones being taken: the state says so. */
    boolean isBusy() { return working || draining; }

    /**
     * The messages waiting — for the site's login, for the builder, for an answer — forgotten, and the orders to undo:
     * the session works on another test, its chat begun again.
     */
    void forgetTheWaiting() {
        waitingForLogin = null;
        heldFor = 0;
        // messages held for the test left are about that test, never the next one
        queued.clear();
        proposed = null;
        choosing = null;
        history.forget();
    }

    /** What the user asked added to the test, on the builder's thread: see {@link TestBuilder#build}. */
    private BuildState build(String request, Credentials siteLogin, TestPlan before) {
        return runBuilder(Said.asIs(request), builder -> builder.build(request, siteLogin), before);
    }

    /** The test's step of that index changed as the user said, on the builder's thread: see {@link TestBuilder#changeStep}. */
    private BuildState changeStep(Said said, int index, String instruction, Credentials siteLogin, TestPlan before) {
        return runBuilder(said, builder -> builder.changeStep(index, instruction, siteLogin), before);
    }

    /**
     * The user's words in the conversation, then the builder's task on a thread of its own, with a new job for Stop;
     * once it has finished, the order is kept to undo — the test {@code before} it, and as it left it, stopped or not
     * —, then the messages enqueued meanwhile are taken. A message refused for want of the site's login is kept, to
     * say again once it is given.
     */
    private BuildState runBuilder(Said said, Consumer<TestBuilder> task, TestPlan before) {
        Enqueued asked = taking != null && taking.message().equals(said) ? taking : new Enqueued(ChatCommand.read(said.english()), said, null);
        // the builder says why it stopped, a login missing included
        return onTheBuilderThread(said, asked, now -> {
            TestBuilder builder = new TestBuilder(session, now, keep);
            try {
                task.accept(builder);
            } finally {
                heldFor = builder.awaitsAnswer();
            }
        }, () -> history.record(before, session.planNow(), said.scrubbed(session::scrub)));
    }

    /**
     * Work on the builder's thread, the conversation working until it ends: {@code asked} taken again once a missing
     * login is given, {@code afterwards} run whatever happened, then the messages enqueued meanwhile taken.
     */
    private BuildState onTheBuilderThread(Said said, Enqueued asked, Consumer<StoppableWork> work, Runnable afterwards) {
        StoppableWork now = new StoppableWork(STOPPED);
        return onTheBuilderThread(said, asked, now, true, () -> work.accept(now), afterwards);
    }

    /** The work of {@link #onTheBuilderThread(Said, Enqueued, Consumer, Runnable)} under {@code now}; a demo ended first when {@code endTheDemo}. */
    private BuildState onTheBuilderThread(Said said, Enqueued asked, StoppableWork now, boolean endTheDemo, Runnable work, Runnable afterwards) {
        session.handToTheBuilder(said, () -> {
            working = true;
            job = now;
            waitingForLogin = null;
        }, endTheDemo);
        Thread.ofVirtual().name("test-builder").start(() -> {
            try {
                work.run();
            } catch (LoginMissingException missing) {
                waitingForLogin = asked;
            } catch (RuntimeException unexpected) {
                LOG.log(Level.WARNING, "the builder stopped", unexpected);
                session.addToChat(Kind.PROBLEM, Said.of("chat.wentWrong", String.valueOf(unexpected.getMessage())));
            } finally {
                afterwards.run();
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

    /**
     * "Let me show you": on the builder's thread, the site opened in a window where the test's last step leaves it,
     * then each thing the user does there a step of the test, saved at once ({@link #shown}). The test {@code before}
     * is kept for "done", which keeps the whole showing as one order to undo.
     */
    private BuildState startShowing(Said message, TestPlan before) {
        Credentials login = siteLogin();
        return onTheBuilderThread(message, new Enqueued(new ChatCommand.ShowYou(), message, null), now -> {
            session.addToChat(Kind.INFO, Said.of("chat.showingOpens"));
            beforeShowing = before;
            stepsShown.set(0);
            try {
                // Stop stops the site opening, the steps played; once the showing has begun, Done ends it
                now.waitFor(() -> session.startShowing(login, this::shown));
                session.addToChat(Kind.INFO, Said.of("chat.showing"));
            } catch (LoginMissingException missing) {
                session.addToChat(Kind.PROBLEM, missing.said());
                throw missing;
            } catch (JTestsException refused) {
                session.addToChat(Kind.of(refused), refused.said());
            }
        }, () -> {});
    }

    /**
     * A thing the user did in the window, told on the browser's thread: a step of the test, at its end, saved at once
     * and said in the chat; a password typed is never kept; the window closed ends the showing as "done" would.
     */
    private void shown(Browser.Shown action) {
        if (!session.isShowing()) return;
        switch (action.kind()) {
            case CLOSED -> {
                session.addToChat(Kind.PROBLEM, Said.of("chat.showingWindowClosed"));
                try {
                    take(new ChatCommand.DoneShowing());
                } catch (JTestsException refused) {
                    session.addToChat(Kind.of(refused), refused.said());
                }
            }
            case SECRET -> session.addToChat(Kind.INFO, Said.of("chat.showingNoPassword"));
            default -> {
                try {
                    int number = session.addShown(action);
                    stepsShown.incrementAndGet();
                    keep.accept(session.testToSave());
                    session.addToChat(Kind.DONE, Said.of("chat.shownStep", number, session.state().steps().getLast().action().caption()));
                } catch (JTestsException refused) {
                    session.addToChat(Kind.PROBLEM, refused.said());
                }
            }
        }
    }

    /**
     * "Done": the showing over, then the whole test played to see the steps shown work out of the window, as the
     * test will run — one order with the showing, which one undo takes back.
     */
    private BuildState doneShowing(Said message) {
        if (!session.isShowing()) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, Said.of("chat.notShowing"));
        }
        session.stopShowing();
        TestPlan before = beforeShowing;
        beforeShowing = null;
        int shown = stepsShown.getAndSet(0);
        if (shown == 0) {
            session.addToChat(Kind.USER, message);
            return session.addToChat(Kind.INFO, Said.of("chat.nothingShown"));
        }
        return runBuilder(message, builder -> builder.playShown(shown, siteLogin()), before);
    }

    /** A question answered on the builder's thread, so that Stop cuts it short and messages sent meanwhile wait: nothing changed, a demo left on. */
    private BuildState ask(Said message, String question) {
        Enqueued asked = taking != null && taking.message().equals(message) ? taking : new Enqueued(new ChatCommand.Ask(question), message, null);
        StoppableWork now = new StoppableWork(STOPPED);
        return onTheBuilderThread(message, asked, now, false, () -> QuestionAnswerer.answer(session, now, question), () -> {});
    }

    /**
     * Whether the command's steps are found by the model: steps to add — not a question, which is offered to Ask —, a
     * step changed or inserted in words, a check found. A change read in words asks the model only when the chat
     * cannot read it itself ({@link TestBuilder#translate}); the others need none.
     */
    private static boolean needsTheModel(ChatCommand command) {
        return switch (command) {
            case ChatCommand.Build build -> !Questions.isQuestion(build.request());
            case ChatCommand.Change _, ChatCommand.Insert _, ChatCommand.Expect _ -> true;
            default -> false;
        };
    }

    /** A message enqueued: what it asks, and the words the chat shows for it. */
    private record Enqueued(ChatCommand command, Said message, Proposal answering, boolean chosen) {

        Enqueued(ChatCommand command, Said message, Proposal answering) {
            this(command, message, answering, false);
        }
    }

    /**
     * A message sent while the builder works: said in the conversation as enqueued, and taken once it has finished.
     * Never waits for the builder.
     */
    private BuildState enqueue(ChatCommand command, Said message) {
        queued.add(new Enqueued(command, message, proposed));
        return session.addToChatAtOnce(Kind.QUEUED, Said.of("chat.enqueued", message));
    }

    /**
     * The messages enqueued while the builder worked, taken in order, until one sets it to work again — or until the
     * chat asked about a step: they then wait for the user's answer ({@link #answerTheHold}).
     */
    private void takeTheEnqueued() {
        if (heldFor > 0) {
            if (queued.isEmpty()) heldFor = 0;
            else session.addToChat(Kind.INFO, Said.count("chat.enqueuedHeld", queued.size(), heldFor));
            return;
        }
        for (Enqueued next = queued.poll(); next != null; next = queued.poll()) {
            try {
                boolean answer = next.command() instanceof ChatCommand.Yes || next.command() instanceof ChatCommand.No;
                if (answer && next.answering() != proposed) {
                    // sent before the change it would answer was said back: it answers nothing
                    session.addToChat(Kind.USER, next.message());
                    session.addToChat(Kind.INFO, Said.of("chat.answerTooEarly", next.message()));
                    continue;
                }
                // typed while the builder worked, ahead of what it would answer: taken as it was sent, never asked about
                take(next.command(), next.message(), true);
            } catch (JTestsException refused) {
                session.addToChat(Kind.of(refused), refused.said());
            }
            if (working) return;
        }
    }

    /**
     * The user's answer about the step the waiting messages are held for: yes goes on with them; undo, or no, takes
     * back the last order — every step it added, not that one alone —, then goes on; any other message is the answer,
     * taken first. The messages then follow, in order.
     */
    private BuildState answerTheHold(ChatCommand command, Said message, boolean chosen) {
        heldFor = 0;
        BuildState done;
        if (command instanceof ChatCommand.Yes && proposed == null) {
            session.addToChat(Kind.USER, message);
            done = session.addToChat(Kind.INFO, Said.of("chat.enqueuedGoOn"));
        } else {
            ChatCommand answer = command instanceof ChatCommand.No && proposed == null ? new ChatCommand.Undo() : command;
            try {
                done = take(answer, message, chosen);
            } catch (JTestsException refused) {
                // the answer refused still ends the hold: the messages waiting are taken, then the refusal is said
                takeTheHeld();
                throw refused;
            }
        }
        if (working) return done;
        takeTheHeld();
        return session.publishAgain();
    }

    /** The messages held until the user answered, taken now that the builder is free. */
    private void takeTheHeld() {
        if (working) return;
        draining = true;
        try {
            takeTheEnqueued();
        } finally {
            draining = false;
        }
    }

    /**
     * The test's login done by hand from now on — a site with a captcha, a code by text message —: JTests' login steps
     * dropped, the test pausing there, in a window, for a person to log in.
     */
    private BuildState loginByHand(Said message) {
        refuseWhileWorking();
        session.addToChat(Kind.USER, message);
        BuildState state = session.state();
        if (state.steps().isEmpty()) return session.addToChat(Kind.PROBLEM, Said.of("chat.noStepSayFirst"));
        if (state.login() != null && state.login().byHand()) return session.addToChat(Kind.INFO, Said.of("chat.alreadyByHand"));
        TestToSave current = session.testToSave();
        TestPlan plan = current.test();
        TestPlan byHand = plan.withLoginByHand();
        try {
            keep.accept(new TestToSave(current.siteId(), byHand));
        } catch (JTestsException refused) {
            return session.addToChat(Kind.PROBLEM, refused.said());
        }
        session.showEditedPlan(byHand, IntStream.range(0, plan.steps().size()).boxed().toList());
        return session.addToChat(Kind.DONE, Said.of("chat.nowByHand", TestPlan.LOGIN_STEP));
    }

    /** A simple change the chat asked, done and saved at once, and said in the conversation. */
    private BuildState editInChat(Said message, List<PlanEdit> edits, Said done) {
        refuseWhileWorking();
        session.addToChat(Kind.USER, message);
        try {
            TestPlan saved = edit.apply(session.testToSave(), edits);
            session.showEditedPlan(saved, edits.stream().map(PlanEdit::from).toList());
        } catch (JTestsException refused) {
            return session.addToChat(Kind.PROBLEM, refused.said());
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

    /** The login given this session for the site of the test worked on; none without one. */
    private Credentials siteLogin() { return loginOf(session.testSiteId()); }

    /** The login given this session for that site; none without one. */
    Credentials loginOf(String siteId) {
        return siteId == null || siteId.isEmpty() ? Credentials.none() : logins.apply(siteId);
    }
}
