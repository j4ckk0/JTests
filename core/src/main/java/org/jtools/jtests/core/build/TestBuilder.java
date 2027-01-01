package org.jtools.jtests.core.build;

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

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;
import java.util.stream.IntStream;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.build.BuildSession.TestToSave;
import org.jtools.jtests.core.build.ChatEntry.Kind;
import org.jtools.jtests.core.build.chat.ChatCommand;
import org.jtools.jtests.core.build.chat.ChatReader;
import org.jtools.jtests.core.build.chat.StepNumbering;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * Build's builder: the work a message asks of the test's steps, said in the conversation as it goes — steps added
 * after the test's, one for each thing it asks (one per line or numbered item), each an action found by the model with
 * its expected result; steps inserted, changed, duplicated, or their checks found again. Each step added is kept at
 * once. It runs on the conversation's builder thread, each step under the session's lock; Stop asks its job to stop,
 * and cuts its wait short.
 */
final class TestBuilder {

    private static final Logger LOG = Logger.getLogger(TestBuilder.class.getName());

    /** What the user can do when the model finds nothing. */
    static final Said STRONGER_MODEL = Said.of("builder.strongerModel");

    private final BuildSession session;
    private final StoppableWork job;
    private final Consumer<TestToSave> keep;
    /** The model's summary when it last said the request was fulfilled: why nothing was added for a thing asked. */
    private String fulfilled;
    private int awaitsAnswer;

    /**
     * The last step the chat asked the user about — its element, the page it went to, a check kept that fails —, for
     * the user to answer before the messages waiting are taken; 0 for none.
     */
    int awaitsAnswer() { return awaitsAnswer; }

    TestBuilder(BuildSession session, StoppableWork job, Consumer<TestToSave> keep) {
        this.session = session;
        this.job = job;
        this.keep = keep;
    }

    /**
     * What the user asked, added to the test, one step for each thing it asks: the site opened first for a new test,
     * the test's steps played again for one that has some. A missing login is said, then thrown on
     * ({@link LoginMissingException}): the conversation keeps the message for when the login is given.
     */
    void build(String request, Credentials siteLogin) {
        try {
            BuildState state;
            boolean fresh = session.isFresh();
            if (fresh) {
                say(Kind.INFO, Said.of("builder.opening"));
                state = stoppable(() -> session.beginOnFirstRequest(request, siteLogin));
            } else {
                int last = lastNumber(session.state());
                say(Kind.INFO, session.keepsTheBrowser() ? Said.of("builder.goingOnByHand", last)
                        : last == TestPlan.OPEN_STEP ? Said.of("builder.playingFirst") : Said.of("builder.playingUpTo", last));
                state = stoppable(() -> session.askMore(request, siteLogin));
            }
            if (!state.ready()) {
                say(Kind.PROBLEM, state.said().isEmpty() ? Said.of("builder.notReady") : state.said());
                return;
            }
            if (fresh) say(Kind.DONE, state.login() != null ? Said.of("builder.loggedIn", TestPlan.LOGIN_STEP) : Said.of("builder.siteOpen", TestPlan.OPEN_STEP));
            else say(Kind.DONE, lastNumber(state) == TestPlan.OPEN_STEP ? Said.of("builder.firstDone") : Said.of("builder.upToDone", lastNumber(state)));
            List<String> asked = ChatReader.stepsAsked(request);
            for (String step : asked) {
                if (job.stopAsked()) {
                    stopped();
                    return;
                }
                session.askFor(step);
                say(Kind.INFO, asked.size() == 1 ? Said.of("builder.finding") : Said.of("builder.findingFor", step));
                if (!addStep() && !job.stopAsked()) {
                    say(Kind.INFO, fulfilled == null || fulfilled.isBlank() ? Said.of("builder.nothingAdded", step)
                            : Said.of("builder.nothingAddedWhy", step, fulfilled));
                }
            }
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            if (refused instanceof LoginMissingException missing) throw missing;
        }
    }

    /**
     * The step at {@code index} replaced by what the user said: the browser taken to the step before it, the model
     * asked for the one action that does it, with its expected result, then the steps after it played again to see
     * they still work. A missing login, as the browser is taken there, is said, then thrown on, as in {@link #build}.
     */
    void changeStep(int index, String instruction, Credentials siteLogin) {
        int number = session.state().firstStepNumber() + index;
        List<PlanStep> after;
        try {
            say(Kind.INFO, Said.of("builder.goingTo", number));
            after = stoppable(() -> session.cutForChange(index, instruction, siteLogin));
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            if (refused instanceof LoginMissingException missing) throw missing;
            return;
        }
        boolean replaced = false;
        try {
            say(Kind.INFO, Said.of("builder.findingAction"));
            replaced = addStep();
        } catch (JTestsException refused) {
            problemOrStopped(refused);
        }
        List<PlanStep> rest = replaced ? after.subList(1, after.size()) : after;
        session.putBack(rest);
        if (!replaced) {
            say(job.stopAsked() ? Kind.INFO : Kind.PROBLEM, Said.of("builder.stepLeft", number));
            return;
        }
        keep.accept(session.testToSave());
        if (rest.isEmpty()) return;
        try {
            say(Kind.INFO, Said.count("builder.playingAfter", 1));
            stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, Said.count("builder.afterStillWork", 1));
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        }
    }

    /**
     * Steps for what the user asked, inserted before the step at {@code index}: the browser taken to the step before it,
     * the model asked for one step for each thing asked, then the steps after them put back, and played again to see
     * they still work. Nothing inserted, they are put back as they were. A missing login, as the browser is taken
     * there, is said, then thrown on, as in {@link #build}.
     */
    void insertSteps(int index, String request, Credentials siteLogin) {
        int number = session.state().firstStepNumber() + index;
        List<PlanStep> after;
        try {
            say(Kind.INFO, Said.of("builder.goingToInsert", number - 1, number));
            after = stoppable(() -> session.cutForChange(index, request, siteLogin));
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            if (refused instanceof LoginMissingException missing) throw missing;
            return;
        }
        int added = 0;
        List<String> asked = ChatReader.stepsAsked(request);
        try {
            for (String step : asked) {
                if (job.stopAsked()) break;
                session.askFor(step);
                say(Kind.INFO, asked.size() == 1 ? Said.of("builder.finding") : Said.of("builder.findingFor", step));
                if (addStep()) added++;
                else if (!job.stopAsked()) say(Kind.INFO, fulfilled == null || fulfilled.isBlank() ? Said.of("builder.nothingInserted", step)
                        : Said.of("builder.nothingInsertedWhy", step, fulfilled));
            }
        } catch (JTestsException refused) {
            problemOrStopped(refused);
        }
        session.putBack(after);
        if (added == 0) {
            say(job.stopAsked() ? Kind.INFO : Kind.PROBLEM, Said.of("builder.noneInserted"));
            return;
        }
        keep.accept(session.testToSave());
        try {
            say(Kind.INFO, Said.count("builder.playingAfter", added));
            stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, Said.count("builder.afterStillWork", added));
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        }
    }

    /**
     * Step {@code index}'s expected result found again for what the user says it should check: the browser taken to
     * the step before it, the step's action done again, out of sight, and the model asked for the check — tried on the
     * page, and asked again when it does not hold, as for a new step. None holds: the step keeps the one it had. A check
     * never changes the page: the steps after it are put back without being played again.
     */
    void expectAt(int index, String request, Credentials siteLogin) {
        int number = session.state().firstStepNumber() + index;
        List<PlanStep> taken;
        try {
            say(Kind.INFO, Said.of("builder.doingAgain", number));
            taken = stoppable(() -> session.cutForCheck(index, "Check after the step just done: " + request, siteLogin));
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            if (refused instanceof LoginMissingException missing) throw missing;
            return;
        }
        PlanStep was = taken.getFirst();
        boolean held = false;
        try {
            say(Kind.INFO, Said.of("builder.findingCheck"));
            held = findExpected(number);
        } catch (JTestsException refused) {
            problemOrStopped(refused);
        }
        if (!held) session.restoreStep(index, was);
        session.putBack(taken.subList(1, taken.size()));
        if (!held) {
            say(job.stopAsked() ? Kind.INFO : Kind.PROBLEM, noCheckHeld(number, was));
            return;
        }
        keep.accept(session.testToSave());
    }

    /**
     * The steps at those indexes done again right after the last of them, in their order, each with its check — no
     * model asked: the same actions —, then the whole test played to see its steps still work: a step done twice may
     * leave the page otherwise for those after it.
     */
    void duplicate(List<Integer> indexes, Credentials siteLogin) {
        BuildState state = session.state();
        int first = state.firstStepNumber(), at = indexes.getLast() + 1;
        List<PlanStep> copies = indexes.stream().map(index -> state.steps().get(index)).toList();
        session.insertCopies(at, copies);
        keep.accept(session.testToSave());
        List<Integer> numbers = indexes.stream().map(index -> first + index).toList();
        int from = first + at, to = from + copies.size() - 1;
        List<Integer> copied = IntStream.rangeClosed(from, to).boxed().toList();
        boolean renumbered = to < first + session.state().steps().size() - 1;
        say(Kind.DONE, copies.size() == 1
                ? Said.of(renumbered ? "builder.duplicatedOneRenumbered" : "builder.duplicatedOne", numbers.getFirst(), from)
                : Said.of(renumbered ? "builder.duplicatedManyRenumbered" : "builder.duplicatedMany", ChatCommand.numbers(numbers), ChatCommand.numbers(copied)));
        try {
            say(Kind.INFO, Said.of("builder.playingTest"));
            stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, Said.of("builder.testStillWorks"));
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        }
    }

    /**
     * The steps the user showed in the window said, then the whole test played out of sight, as it will run, to see
     * they work there too: a target the page proposed may find nothing once played anew.
     */
    void playShown(int count, Credentials siteLogin) {
        say(Kind.DONE, Said.count("builder.shown", count, count));
        try {
            say(Kind.INFO, Said.of("builder.playingTest"));
            stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, Said.of("builder.testStillWorks"));
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        }
    }

    /**
     * A value replaced in every step that types it, chooses it or checks it, then the test played to see its steps
     * still work: the page may answer otherwise to the new value. Kept once more then: playing it writes the value the
     * way its field takes it, or puts the test back as it was when the field does not.
     */
    void replaceValue(String from, String to, String request, Credentials siteLogin) {
        List<Integer> changed;
        try {
            changed = session.replaceValue(from, to, request);
        } catch (JTestsException refused) {
            say(Kind.PROBLEM, refused.said());
            return;
        }
        if (changed.isEmpty()) {
            say(Kind.PROBLEM, Said.of("builder.valueNotFound", from));
            return;
        }
        keep.accept(session.testToSave());
        int first = session.state().firstStepNumber();
        say(Kind.DONE, Said.of("builder.valueReplaced", from, to, ChatCommand.named(changed.stream().map(index -> first + index).toList())));
        try {
            say(Kind.INFO, Said.of("builder.playingTest"));
            stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, Said.of("builder.testStillWorks"));
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        } finally {
            keep.accept(session.testToSave());
        }
    }

    /** One edit of several, on the step at {@code index}: a check found again, or the step changed. */
    record StepEdit(int index, ChatCommand edit) {}

    /**
     * Several checks or changes, one after another, each said as it starts: Stop ends them there, those done kept.
     * Checks alone are found in one play of the test (checksInOnePass): a change, which may leave the page otherwise,
     * has each edit play the test again.
     */
    void several(List<StepEdit> edits, Credentials siteLogin) {
        if (edits.stream().allMatch(edit -> edit.edit() instanceof ChatCommand.Expect)) {
            checksInOnePass(edits, siteLogin);
            return;
        }
        for (int i = 0; i < edits.size(); i++) {
            if (job.stopAsked()) {
                stopped();
                return;
            }
            StepEdit next = edits.get(i);
            say(Kind.INFO, Said.of("builder.editOf", i + 1, edits.size(), next.edit().said()));
            switch (next.edit()) {
                case ChatCommand.Expect expect -> expectAt(next.index(), expect.request(), siteLogin);
                case ChatCommand.Change change -> changeStep(next.index(), change.instruction(), siteLogin);
                default -> throw new IllegalArgumentException("only checks and changes: " + next.edit());
            }
        }
    }

    /**
     * Checks of several steps found again in one play of the test, in the steps' order: the browser taken to the
     * first, its action done again and its check found as {@link #expectAt} does, then the steps up to the next played
     * on from there — a check never changes the page —, and so on. The test is saved once, with every step put back;
     * Stop, or a step that no longer works, ends them there, the checks found kept.
     */
    private void checksInOnePass(List<StepEdit> edits, Credentials siteLogin) {
        List<StepEdit> inOrder = edits.stream().sorted(Comparator.comparingInt(StepEdit::index)).toList();
        int first = session.state().firstStepNumber();
        List<PlanStep> held;
        StepEdit start = inOrder.getFirst();
        try {
            say(Kind.INFO, Said.of("builder.editOf", 1, inOrder.size(), start.edit().said()));
            say(Kind.INFO, Said.of("builder.doingAgain", first + start.index()));
            held = stoppable(() -> session.cutForCheck(start.index(), checkAsked(start), siteLogin));
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            if (refused instanceof LoginMissingException missing) throw missing;
            return;
        }
        boolean anyHeld = false;
        for (int i = 0; ; i++) {
            StepEdit edit = inOrder.get(i);
            int number = first + edit.index();
            PlanStep was = held.getFirst();
            boolean found = false;
            try {
                say(Kind.INFO, Said.of("builder.findingCheck"));
                found = findExpected(number);
            } catch (JTestsException refused) {
                problemOrStopped(refused);
            }
            if (found) anyHeld = true;
            else {
                session.restoreStep(edit.index(), was);
                if (!job.stopAsked()) say(Kind.PROBLEM, noCheckHeld(number, was));
            }
            List<PlanStep> rest = held.subList(1, held.size());
            if (i == inOrder.size() - 1 || job.stopAsked()) {
                session.putBack(rest);
                if (job.stopAsked()) stopped();
                break;
            }
            StepEdit next = inOrder.get(i + 1);
            int between = next.index() - edit.index() - 1;
            try {
                say(Kind.INFO, Said.of("builder.editOf", i + 2, inOrder.size(), next.edit().said()));
                say(Kind.INFO, Said.of("builder.doingAgainFrom", first + next.index(), number));
                held = stoppable(() -> session.advanceForCheck(rest, between, checkAsked(next)));
            } catch (JTestsException refused) {
                problemOrStopped(refused);
                break;
            }
        }
        if (anyHeld) keep.accept(session.testToSave());
    }

    /** No check found for step {@code number}: it keeps the one it had, or none. */
    private static Said noCheckHeld(int number, PlanStep was) {
        return was.expected() == null ? Said.of("builder.noCheckWithout", number) : Said.of("builder.noCheckOwn", number, was.expected().caption());
    }

    private static String checkAsked(StepEdit edit) {
        return "Check after the step just done: " + ((ChatCommand.Expect) edit.edit()).request();
    }

    /** The expected result of the step just done, asked until one holds: whether one did. */
    private boolean findExpected(int number) {
        while (!job.stopAsked()) {
            switch (stoppable(session::proposeNext)) {
                case StepOutcome.Check _ -> {
                    switch (stoppable(session::performCheck)) {
                        case StepOutcome.Checked(BrowserStep check, int checked, Said failsNow) -> {
                            say(Kind.DONE, Said.of("builder.nowChecks", checked, check.caption()));
                            // the check asked for, kept: the site does not do it now
                            if (!failsNow.isEmpty()) {
                                say(Kind.PROBLEM, Said.of("builder.checkFailsNow", checked, failsNow));
                                awaitsAnswer = checked;
                            }
                            return true;
                        }
                        case StepOutcome.NotHeld(Said said) -> say(Kind.INFO, said);
                        case StepOutcome.NoExpected _ -> {
                            return false;
                        }
                        case StepOutcome.CheckedItself _ -> throw new IllegalStateException("the check the user asked for is never replaced: step " + number);
                    }
                }
                case StepOutcome.NoExpected _ -> {
                    return false;
                }
                case StepOutcome.Action _, StepOutcome.Finished _, StepOutcome.CheckedItself _ -> throw new IllegalStateException("an expected result is asked for step " + number);
            }
        }
        stopped();
        return false;
    }

    /**
     * A change of the steps JTests could not read by itself, read as one edit and handed to {@code proposed}, which
     * says it back for a yes: nothing is changed here. Steps the sentence names by their words are numbered first
     * ({@link StepNumbering}): JTests may then read it with no model; else the model gets the numbered sentence (a small
     * model often takes the step next to the one named), or the sentence as said when only some were numbered. When
     * no edit is read, the chat says the orders JTests reads.
     */
    void translate(String sentence, Consumer<ChatCommand> proposed) {
        BuildState now = session.state();
        StepNumbering.Numbering numbering = StepNumbering.numbering(sentence, now.steps(), now.firstStepNumber());
        String numbered = numbering.text();
        Optional<ChatCommand> own = StepNumbering.readNumbered(numbered);
        if (own.isPresent()) {
            proposed.accept(own.get());
            return;
        }
        try {
            session.requireModel();
        } catch (JTestsException none) {
            // read by no model: said so, not the forms the chat reads, which this sentence is not one of
            say(Kind.PROBLEM, none.said());
            return;
        }
        say(Kind.INFO, Said.of("builder.readingChange"));
        // numbered in part only, the sentence mixes numbers and words: the model reads it better as it was said
        String asked = numbered.isEmpty() || numbering.partial() ? sentence : numbered;
        Optional<ChatCommand> edit;
        try {
            edit = stoppable(() -> session.translate(asked));
        } catch (JTestsException failed) {
            if (job.stopAsked()) {
                stopped();
                return;
            }
            LOG.info(() -> "no edit read: " + failed.getMessage());
            say(Kind.PROBLEM, ChatCommand.Unclear.HELP);
            return;
        }
        if (edit.isEmpty()) say(Kind.PROBLEM, ChatCommand.Unclear.HELP);
        else proposed.accept(edit.get());
    }

    /** The number of the test's last step: its last action's, else its login's, else opening the site's. */
    private static int lastNumber(BuildState state) {
        if (!state.steps().isEmpty()) return state.firstStepNumber() + state.steps().size() - 1;
        return state.login() != null ? TestPlan.LOGIN_STEP : TestPlan.OPEN_STEP;
    }

    /**
     * Adds one action, with its expected result: whether it did — not when the model says there is nothing to do, or
     * the user stopped it. A step still waiting for its expected result — the last message stopped before it came —
     * has it settled first: this call ends only once an action of its own is added and settled.
     */
    private boolean addStep() {
        boolean added = false;
        while (!job.stopAsked()) {
            StepOutcome.Offer offer;
            try {
                offer = stoppable(session::proposeNext);
            } catch (JTestsException nothing) {
                if (job.stopAsked()) throw nothing;
                throw new JTestsException(Said.sentences(nothing.said(), STRONGER_MODEL));
            }
            switch (offer) {
                case StepOutcome.Finished(String summary) -> {
                    fulfilled = summary;
                    return added;
                }
                case StepOutcome.NoExpected(Said said) -> {
                    // no expected result found: the action stays without one
                    say(Kind.INFO, said);
                    keep.accept(session.testToSave());
                    if (added) return true;
                }
                case StepOutcome.CheckedItself own -> {
                    keepOwnCheck(own);
                    if (added) return true;
                }
                case StepOutcome.Check _ -> {
                    if (checkExpected() && added) return true;
                }
                case StepOutcome.Action action -> {
                    if (added) {
                        // one step per thing asked: a further action is not this one's to add
                        session.rejectProposal("");
                        return true;
                    }
                    StepOutcome.Added done = stoppable(session::performAction);
                    added = true;
                    PlanStep step = done.step();
                    say(Kind.DONE, Said.of("builder.stepAdded", done.number(), step.action().caption(), step.action().describe()));
                    if (!done.failsNow().isEmpty()) {
                        // a check of what the site should do: a defect found, not a step refused
                        say(Kind.PROBLEM, Said.of("builder.checkFailsNow", done.number(), done.failsNow()));
                        awaitsAnswer = done.number();
                    }
                    if (!action.unnamed().isEmpty()) {
                        say(Kind.INFO, Said.of("builder.actsOnUnnamed", done.number(), action.unnamed()));
                        awaitsAnswer = done.number();
                    }
                    if (!done.landing().isEmpty()) {
                        say(Kind.INFO, Said.of("builder.goesTo", done.number(), done.landing()));
                        awaitsAnswer = done.number();
                    }
                    keep.accept(session.testToSave());
                }
            }
        }
        stopped();
        return added;
    }

    /**
     * The expected result on offer checked on the page: kept when it holds, else another is asked for. Whether the
     * step is settled: its expected result held, or it is kept without one.
     */
    private boolean checkExpected() {
        return switch (stoppable(session::performCheck)) {
            case StepOutcome.Checked(BrowserStep check, int number, Said failsNow) when !failsNow.isEmpty() -> {
                // the check asked for is kept, though the site does not do it now: never said to hold
                say(Kind.PROBLEM, Said.of("builder.expectedFailsNow", number, check.caption(), failsNow));
                awaitsAnswer = number;
                keep.accept(session.testToSave());
                yield true;
            }
            case StepOutcome.Checked(BrowserStep check, int number, _) -> {
                say(Kind.DONE, Said.of("builder.checked", number, check.caption()));
                keep.accept(session.testToSave());
                yield true;
            }
            case StepOutcome.CheckedItself own -> {
                keepOwnCheck(own);
                yield true;
            }
            case StepOutcome.NotHeld(Said said) -> {
                say(Kind.INFO, said);
                yield false;
            }
            case StepOutcome.NoExpected(Said said) -> {
                say(Kind.INFO, said);
                keep.accept(session.testToSave());
                yield true;
            }
        };
    }

    private void keepOwnCheck(StepOutcome.CheckedItself own) {
        say(Kind.DONE, Said.of("builder.checkedItself", own.number(), own.check().caption()));
        keep.accept(session.testToSave());
    }

    /** What the builder says when the user stopped it, once; any other refusal, as a problem — one the site's login settles, so. */
    private void problemOrStopped(JTestsException refused) {
        if (job.stopAsked()) stopped();
        else say(Kind.of(refused), refused.said());
    }

    private boolean saidStopped;

    private void stopped() {
        if (saidStopped) return;
        saidStopped = true;
        say(Kind.INFO, Said.of("chat.stopped"));
    }

    /**
     * A wait of the builder — the model's answer, the browser opening the site or playing steps — which Stop cuts
     * short: then it ends with {@value Conversation#STOPPED}. What the builder saves is never inside one, so that no
     * file is left half written.
     */
    private <T> T stoppable(Supplier<T> wait) {
        return job.waitFor(wait::get);
    }

    private void say(Kind kind, Said said) {
        session.addToChat(kind, said);
    }
}
