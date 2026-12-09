package org.jtools.jtests.core.guide;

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

import java.util.List;
import java.util.function.Consumer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.guide.GuideSession.Connection;
import org.jtools.jtests.core.guide.GuideSession.GuideToSave;
import org.jtools.jtests.core.guide.GuideState.ChatEntry.Kind;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;

/**
 * The chat's builder: a message adds steps after the test's — one step for each thing it asks, one per line or
 * numbered item, each an action found by the model with its expected result —, without asking the user, and said in
 * the conversation as it goes. Each step added is kept at once. It runs on the session's builder thread, each step
 * under the session's lock.
 */
final class TestBuilder {

    /** What the user can do when the model finds nothing. */
    static final String STRONGER_MODEL = " Say it otherwise, change a step — or choose a stronger language model (Claude online, "
            + "qwen3 offline): small models miss elements.";

    private final GuideSession session;
    private final Consumer<GuideToSave> keep;

    TestBuilder(GuideSession session, Consumer<GuideToSave> keep) {
        this.session = session;
        this.keep = keep;
    }

    /**
     * What the user asked, added to the test, one step for each thing it asks: the site opened first for a new test,
     * the test's steps played again for one that has some.
     */
    void build(String request, Credentials siteLogin) {
        try {
            GuideState state;
            boolean fresh = session.isFresh();
            if (fresh) {
                say(Kind.INFO, "Opening the site out of sight, and logging in…");
                state = session.stoppable(() -> session.begin(request, siteLogin));
            } else {
                int last = lastNumber(session.state());
                say(Kind.INFO, session.keepsTheBrowser()
                        ? "Going on from step " + last + ", where the browser is: the login by hand is kept."
                        : "Playing " + upTo(last).toLowerCase(java.util.Locale.ROOT) + " out of sight, to add after step " + last + "…");
                state = session.stoppable(() -> session.askMore(request, siteLogin));
            }
            if (!state.ready()) {
                say(Kind.PROBLEM, state.message().isEmpty() ? "The site is not ready." : state.message());
                return;
            }
            if (fresh) say(Kind.DONE, state.login() != null ? "Logged in: the login is step " + TestPlan.LOGIN_STEP + ", after opening the site." : "The site is open: opening it is step " + TestPlan.OPEN_STEP + ".");
            else say(Kind.DONE, upTo(lastNumber(state)) + " done: the new actions go after step " + lastNumber(state) + ".");
            List<String> asked = ChatCommand.stepsAsked(request);
            for (String step : asked) {
                if (session.stopAsked()) {
                    stopped();
                    return;
                }
                session.aim(step);
                say(Kind.INFO, asked.size() == 1 ? "Finding the step…" : "Finding the step for “" + step + "”…");
                if (!addStep() && !session.stopAsked()) {
                    String why = session.state().finished();
                    say(Kind.INFO, "Nothing added for “" + step + "”" + (why == null || why.isBlank() ? "." : ": " + why));
                }
            }
        } catch (JTestsException refused) {
            problemOrStopped(refused);
        }
    }

    /**
     * The step at {@code index} replaced by what the user said: the browser taken to the step before it, the model
     * asked for the one action that does it, with its expected result, then the steps after it played again to see
     * they still work.
     */
    void change(int index, String instruction, Credentials siteLogin) {
        int number = session.state().firstStepNumber() + index;
        List<PlanStep> after;
        try {
            say(Kind.INFO, "Going to step " + number + " out of sight…");
            after = session.stoppable(() -> session.cutForChange(index, instruction, siteLogin));
        } catch (JTestsException refused) {
            problemOrStopped(refused);
            return;
        }
        boolean replaced = false;
        try {
            say(Kind.INFO, "Finding the action that does it…");
            replaced = addStep();
        } catch (JTestsException refused) {
            problemOrStopped(refused);
        }
        List<PlanStep> rest = replaced ? after.subList(1, after.size()) : after;
        session.putBack(rest);
        if (!replaced) {
            say(session.stopAsked() ? Kind.INFO : Kind.PROBLEM, "Step " + number + " is left as it was.");
            return;
        }
        keep.accept(session.testToSave());
        if (rest.isEmpty()) return;
        try {
            say(Kind.INFO, "Playing the steps after it, to check they still work…");
            session.stoppable(() -> session.playToTheEnd(siteLogin));
            say(Kind.DONE, "The steps after it still work.");
        } catch (JTestsException broken) {
            problemOrStopped(broken);
        }
    }

    /** The number of the test's last step: its last action's, else its login's, else opening the site's. */
    private static int lastNumber(GuideState state) {
        if (!state.steps().isEmpty()) return state.firstStepNumber() + state.steps().size() - 1;
        return state.login() != null ? TestPlan.LOGIN_STEP : TestPlan.OPEN_STEP;
    }

    /** "Step 1", or "Steps 1 to N". */
    private static String upTo(int last) {
        return last == TestPlan.OPEN_STEP ? "Step 1" : "Steps 1 to " + last;
    }

    /**
     * Adds one action, with its expected result: whether it did — not when the model says there is nothing to do, or
     * the user stopped it.
     */
    private boolean addStep() {
        boolean added = false;
        while (!session.stopAsked()) {
            GuideState state;
            try {
                state = session.stoppable(session::proposeNext);
            } catch (JTestsException nothing) {
                if (session.stopAsked()) throw nothing;
                throw new JTestsException(nothing.getMessage() + STRONGER_MODEL);
            }
            if (state.finished() != null) return added;
            if (state.proposal() == null) {
                // no expected result found: the action stays without one
                if (!state.message().isEmpty()) say(Kind.INFO, state.message());
                keep.accept(session.testToSave());
                if (added) return true;
                continue;
            }
            if (state.expecting()) {
                checkExpected(state);
                if (added && !session.state().expecting()) return true;
                continue;
            }
            if (added) {
                // one step per thing asked: a further action is not this one's to add
                session.rejectProposal("");
                return true;
            }
            GuideState done = session.stoppable(session::performProposal);
            added = true;
            PlanStep step = done.steps().getLast();
            say(Kind.DONE, "Step " + (done.firstStepNumber() + done.steps().size() - 1) + " added: " + step.action().caption()
                    + " (" + step.action().describe() + ")");
            keep.accept(session.testToSave());
        }
        stopped();
        return added;
    }

    /** The expected result on offer checked on the page: kept when it holds, else another is asked for. */
    private void checkExpected(GuideState offered) {
        int number = offered.proposalNumber();
        String caption = offered.proposal().caption();
        GuideState checked = session.stoppable(session::performProposal);
        if (!checked.expecting() && checked.steps().getLast().expected() != null) {
            say(Kind.DONE, "Step " + number + " checked: " + caption);
            keep.accept(session.testToSave());
        } else if (!checked.message().isEmpty()) {
            say(Kind.INFO, checked.message());
            if (!checked.expecting()) keep.accept(session.testToSave());
        }
    }

    /** What the builder says when the user stopped it, once; any other refusal, as a problem. */
    private void problemOrStopped(JTestsException refused) {
        if (session.stopAsked()) stopped();
        else say(Kind.PROBLEM, refused.getMessage());
    }

    private boolean saidStopped;

    private void stopped() {
        if (saidStopped) return;
        saidStopped = true;
        say(Kind.INFO, GuideSession.STOPPED);
    }

    private void say(Kind kind, String text) {
        session.say(kind, text);
    }
}
