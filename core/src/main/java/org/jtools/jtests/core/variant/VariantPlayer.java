package org.jtools.jtests.core.variant;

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

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.variant.LimitVariants.Variant;

/**
 * Plays a test and its variants out of sight, each in a browser of its own, logged in anew with the test's own login
 * steps: the base first, which must pass from end to end — the fields' limits read just before each step that types or
 * chooses, and how the page took each step —, then each variant, step by step, until the site takes it otherwise than
 * the base. What tells it, first, is a step that can no longer be done or a check that no longer holds; before that,
 * a page that is not the base's — another address, status, title or headings — stops it at once, without waiting for
 * the next step to time out. The messages a page shows are kept to be seen, never compared: they say back what was
 * typed. Where the site took it otherwise, the texts it showed that the base's page did not are offered as checks,
 * each verified there first. Every text read of the site is scrubbed of the login.
 */
public final class VariantPlayer {

    /** How the site took a variant. */
    public enum Verdict {
        /** As the base: every step done, every check held, every page the base's. */
        SAME,
        /** Another page than the base's, after the step said: the site took the value otherwise. */
        DIFFERS,
        /** A step after the changed one could no longer be done: the site did not go on as with the base. */
        STEP_NOT_DONE,
        /** A check of the test no longer held. */
        CHECK_FAILED,
        /** The value could not be put in the field, or the field kept only part of it: what the site does with it is not known. */
        NOT_ENTERED,
        /** A step before the changed one failed: the site is not as it was for the base, and the variant says nothing. */
        UNSURE,
    }

    /**
     * A variant played: how the site took it, at which step (its number), the base's page there and the variant's —
     * null when none was read —, why a step or a check failed (scrubbed; empty when none did), and the checks that
     * held there and not on the base's page, to choose from: what a test of that variant would verify.
     */
    public record Outcome(Variant variant, Verdict verdict, int stepNumber, PageReaction base, PageReaction seen, String why,
            List<BrowserStep> checks) {
        public Outcome {
            checks = List.copyOf(checks);
        }
    }

    /** The base played: its fields' limits and how the page took each step, by step number. */
    public record Base(TestPlan plan, Map<Integer, FieldLimits> limits, Map<Integer, PageReaction> reactions) {
        public Base {
            limits = Map.copyOf(limits);
            reactions = Map.copyOf(reactions);
        }
    }

    /** Told after each play: how many of the variants were played, and of how many. */
    @FunctionalInterface
    public interface Progress {
        void played(int done, int of);
    }

    private final Browsers browsers;
    private final Credentials login;

    /** {@code login}: the site's, which the test's login steps type; never shown, every text read scrubbed of it. */
    public VariantPlayer(Browsers browsers, Credentials login) {
        this.browsers = Objects.requireNonNull(browsers);
        this.login = Objects.requireNonNull(login);
    }

    /**
     * Plays the base, then each of its limit variants ({@link LimitVariants}), the job's stop asked looked at between
     * plays: the variants played until then are answered. Refused for a test logged in by hand, which nobody logs in
     * out of sight, and for a base that fails: its variants would say nothing.
     */
    public List<Outcome> playLimits(TestPlan plan, StoppableWork job, Progress progress) throws BrowserException {
        Base base = playBase(plan, job);
        List<Variant> variants = LimitVariants.of(plan, base.limits());
        List<Outcome> outcomes = new ArrayList<>();
        progress.played(0, variants.size());
        for (Variant variant : variants) {
            if (job.stopAsked()) break;
            outcomes.add(play(base, variant, job));
            progress.played(outcomes.size(), variants.size());
        }
        return outcomes;
    }

    /** The base played from end to end, its limits and reactions read: refused, as {@link #playLimits} says. */
    public Base playBase(TestPlan plan, StoppableWork job) throws BrowserException {
        if (plan.loginByHand()) throw new JTestsException(Said.of("variants.loginByHand"));
        Map<Integer, FieldLimits> limits = new HashMap<>();
        Map<Integer, PageReaction> reactions = new HashMap<>();
        Browser browser = job.waitFor(() -> browsers.launch(false));
        try {
            int number = TestPlan.OPEN_STEP;
            try {
                job.waitFor(() -> open(browser, plan));
                for (int index = 0; index < plan.steps().size(); index++) {
                    number = plan.stepNumber(index);
                    PlanStep step = plan.steps().get(index);
                    BrowserStep action = step.action();
                    if (typesOrChooses(action)) {
                        try {
                            limits.put(number, job.waitFor(() -> browser.limits(action.target())));
                        } catch (BrowserException unread) {
                            // a field whose limits cannot be read is not varied: the base goes on
                        }
                    }
                    job.waitFor(() -> perform(browser, action));
                    reactions.put(number, scrubbed(job.waitFor(browser::reaction)));
                    if (step.expected() != null) job.waitFor(() -> perform(browser, step.expected()));
                }
            } catch (BrowserException failed) {
                throw new JTestsException(Said.of("variants.baseFails", number, login.scrub(failed.getMessage())));
            }
        } finally {
            browser.close();
        }
        return new Base(plan, limits, reactions);
    }

    /** One variant played in a browser of its own, as far as the site takes it as the base. */
    public Outcome play(Base base, Variant variant, StoppableWork job) throws BrowserException {
        TestPlan plan = variant.plan();
        int changed = variant.stepNumber();
        String baseValue = base.plan().steps().get(changed - plan.firstStepNumber()).action().value();
        Target field = plan.steps().get(changed - plan.firstStepNumber()).action().target();
        Browser browser = job.waitFor(() -> browsers.launch(false));
        try {
            try {
                job.waitFor(() -> open(browser, plan));
            } catch (BrowserException failed) {
                return new Outcome(variant, Verdict.UNSURE, TestPlan.OPEN_STEP, null, null, login.scrub(failed.getMessage()), List.of());
            }
            for (int index = 0; index < plan.steps().size(); index++) {
                int number = plan.stepNumber(index);
                PlanStep step = plan.steps().get(index);
                PageReaction expected = base.reactions().get(number);
                try {
                    job.waitFor(() -> perform(browser, step.action()));
                } catch (BrowserException failed) {
                    String why = login.scrub(failed.getMessage());
                    if (number < changed) return new Outcome(variant, Verdict.UNSURE, number, expected, null, why, List.of());
                    if (number == changed) return new Outcome(variant, Verdict.NOT_ENTERED, number, expected, null, why, List.of());
                    PageReaction seen = scrubbed(job.waitFor(browser::reaction));
                    return new Outcome(variant, Verdict.STEP_NOT_DONE, number, expected, seen, why, checks(browser, job, expected, seen, field));
                }
                if (number == changed && step.action().action() == StepAction.FILL
                        && !job.waitFor(() -> browser.holds(step.action().target(), step.action().value()))) {
                    return new Outcome(variant, Verdict.NOT_ENTERED, number, expected, null, "", List.of());
                }
                PageReaction seen = scrubbed(job.waitFor(browser::reaction));
                if (number >= changed && expected != null && !samePage(expected, seen)) {
                    return new Outcome(variant, Verdict.DIFFERS, number, expected, seen, "", checks(browser, job, expected, seen, field));
                }
                if (step.expected() != null) {
                    try {
                        job.waitFor(() -> perform(browser, step.expected()));
                    } catch (BrowserException failed) {
                        // the changed step's own check may look for the value the base typed: not the site's doing
                        boolean echo = number == changed && step.expected().value() != null && !baseValue.isEmpty()
                                && step.expected().value().contains(baseValue);
                        if (!echo) {
                            Verdict verdict = number < changed ? Verdict.UNSURE : Verdict.CHECK_FAILED;
                            return new Outcome(variant, verdict, number, expected, seen, login.scrub(failed.getMessage()),
                                    verdict == Verdict.UNSURE ? List.of() : checks(browser, job, expected, seen, field));
                        }
                    }
                }
            }
            return new Outcome(variant, Verdict.SAME, plan.stepNumber(plan.steps().size() - 1), null, null, "", List.of());
        } finally {
            browser.close();
        }
    }

    /** The site opened anew, not logged in, then the test's login steps and the page it starts from: as Demo does. */
    private Void open(Browser browser, TestPlan plan) throws BrowserException {
        browser.openForLoginByHand(plan.url(), login);
        for (BrowserStep step : plan.loginSteps()) browser.perform(step);
        if (plan.start() != null) browser.perform(plan.start());
        // what opening and the login did is not a step's
        browser.reaction();
        return null;
    }

    private static Void perform(Browser browser, BrowserStep step) throws BrowserException {
        browser.perform(step);
        return null;
    }

    private static boolean typesOrChooses(BrowserStep step) {
        return (step.action() == StepAction.FILL || step.action() == StepAction.SELECT) && step.target() != null;
    }

    /**
     * Whether it is the same page as the base's: its address's path, its status, title and headings. Not its messages
     * — they say back what was typed —, nor the fields it marks wrong, which a form shows from the start.
     */
    static boolean samePage(PageReaction base, PageReaction seen) {
        return pathOf(base.url()).equals(pathOf(seen.url())) && base.status() == seen.status() && base.title().equals(seen.title())
                && base.headings().equals(seen.headings());
    }

    private static String pathOf(String url) {
        try {
            URI address = URI.create(url);
            return Objects.toString(address.getHost(), "") + ":" + address.getPort() + Objects.toString(address.getPath(), "");
        } catch (IllegalArgumentException unreadable) {
            return url;
        }
    }

    /**
     * The checks a test of the variant could make there, each verified on the page first: a message or a heading the
     * base's page did not show is visible; and, when the page shows none but kept a field the browser refuses, the
     * changed field is still there — the form was not sent.
     */
    private List<BrowserStep> checks(Browser browser, StoppableWork job, PageReaction base, PageReaction seen, Target field) {
        if (seen == null) return List.of();
        List<String> shown = new ArrayList<>();
        for (String text : seen.messages()) if (base == null || !base.messages().contains(text)) shown.add(text);
        for (String text : seen.headings()) if (base == null || !base.headings().contains(text)) shown.add(text);
        List<BrowserStep> candidates = new ArrayList<>();
        for (String text : shown.stream().distinct().toList()) {
            candidates.add(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, text), null, "“" + text + "” is shown"));
        }
        if (candidates.isEmpty() && !seen.invalidFields().isEmpty()) {
            candidates.add(new BrowserStep(StepAction.EXPECT_VISIBLE, field, null, "The form is still shown: it was not sent"));
        }
        List<BrowserStep> held = new ArrayList<>();
        for (BrowserStep check : candidates) {
            try {
                job.waitFor(() -> perform(browser, check));
                held.add(check);
            } catch (BrowserException doesNotHold) {
                // a text the page showed for a moment only, or a target found more than once: not offered
            } catch (StoppableWork.Stopped stopped) {
                break;
            }
        }
        return held;
    }

    private PageReaction scrubbed(PageReaction reaction) {
        return new PageReaction(login.scrub(reaction.url()), reaction.status(), login.scrub(reaction.title()), scrubbed(reaction.headings()),
                scrubbed(reaction.messages()), scrubbed(reaction.invalidFields()), scrubbed(reaction.dialogs()), scrubbed(reaction.scriptErrors()));
    }

    private List<String> scrubbed(List<String> texts) {
        return texts.stream().map(login::scrub).toList();
    }
}
