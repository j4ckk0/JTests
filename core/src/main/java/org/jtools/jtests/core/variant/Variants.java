package org.jtools.jtests.core.variant;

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
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.SiteJobs;
import org.jtools.jtests.core.StoppableWork;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.variant.VariantPlayer.Outcome;
import org.jtools.jtests.core.variant.VariantPlayer.Verdict;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Sites;
import org.jtools.jtests.core.workbench.TestLibrary;
import org.jtools.jtests.core.workbench.TestSuite;

/**
 * The monkey test: a test's variants played out of sight ({@link VariantPlayer}) — one play at a time for a site, on
 * a thread and in browsers of its own, never Build's —, only once the user let them send the site's forms; what each
 * found kept for the session; a variant kept as a test of its own, cut at the step where the site took it otherwise,
 * with the check the user chose there, and put in the suite of the test's variants.
 */
public final class Variants {

    private static final Logger LOG = Logger.getLogger(Variants.class.getName());

    /**
     * A site's play of a test's variants: under way, with how many were played of how many (0 of 0 while the test
     * itself plays), and why it waits, empty when it does not; or how it ended — the variants played, and why it stopped
     * short (scrubbed), empty when it did not.
     */
    public record Play(String testName, boolean running, int played, int of, List<Outcome> outcomes, Said note) {
        public static final Play NONE = new Play("", false, 0, 0, List.of(), Said.NOTHING);

        public Play {
            outcomes = List.copyOf(outcomes);
        }
    }

    private final Browsers browsers;
    private final Sites sites;
    private final TestLibrary library;
    private final Map<String, Play> plays = new ConcurrentHashMap<>();
    private final SiteJobs jobs = new SiteJobs("variants");

    public Variants(Browsers browsers, Sites sites, TestLibrary library) {
        this.browsers = browsers;
        this.sites = sites;
        this.library = library;
    }

    /** The site's play under way, or its last this session; {@link Play#NONE} before any. */
    public Play play(String siteId) {
        return plays.getOrDefault(siteId, Play.NONE);
    }

    /**
     * Starts playing the test's variants: refused until the user let the site's variants send its forms, while
     * the site plays some already, and for a test with no plan to play.
     */
    public void start(String siteId, String testName) {
        Site site = sites.require(siteId);
        if (!site.variantsMaySend()) throw new JTestsException(Said.of("variants.askFirst", site.name()));
        TestPlan plan = library.plan(siteId, testName);
        synchronized (plays) {
            if (play(siteId).running()) throw new JTestsException(Said.of("variants.alreadyPlaying", play(siteId).testName()));
            plays.put(siteId, new Play(testName, true, 0, 0, List.of(), Said.NOTHING));
        }
        VariantPlayer player = new VariantPlayer(browsers, sites.login(siteId), waiting -> plays.computeIfPresent(siteId,
                (id, play) -> new Play(play.testName(), true, play.played(), play.of(), play.outcomes(), waiting)));
        jobs.start(siteId, Said.of("variants.stopped").english(), job -> run(siteId, plan, player, job));
    }

    private void run(String siteId, TestPlan plan, VariantPlayer player, StoppableWork job) {
        List<Outcome> found = new ArrayList<>();
        Said note = Said.NOTHING;
        try {
            found.addAll(player.playVariants(plan, job, (done, of) -> plays.put(siteId, new Play(plan.className(), true, done, of, List.of(), Said.NOTHING))));
        } catch (StoppableWork.Stopped stopped) {
            note = Said.of("variants.stopped");
        } catch (JTestsException failed) {
            note = failed.said().scrubbed(sites.login(siteId)::scrub);
        } catch (BrowserException | RuntimeException failed) {
            note = Said.of("variants.failed", sites.login(siteId).scrub(String.valueOf(failed.getMessage())));
            LOG.warning(() -> "the variants of " + siteId + "/" + plan.className() + " stopped: " + failed.getClass().getSimpleName());
        }
        if (note.isEmpty() && job.stopAsked()) note = Said.of("variants.stopped");
        if (note.isEmpty() && player.loginLimited()) note = Said.of("variants.loginLimited");
        // the plays made, as the player counted them: a walk that found nothing to click is played, and shows nothing
        Play last = play(siteId);
        int of = Math.max(last.of(), found.size()), played = Math.max(last.played(), found.size());
        plays.put(siteId, new Play(plan.className(), false, played, of, found, note));
        LOG.info(() -> "variants of " + siteId + "/" + plan.className() + ": " + found.size() + " played");
    }

    /** Asks the site's play to stop: the variants played until then are kept. */
    public void stop(String siteId) {
        jobs.stop(siteId);
    }

    /**
     * Keeps a variant the site played this session as a test of its own, in the suite of its base's variants ({@code
     * <Base>Variants}, made when it has none): cut at the step where the site took it otherwise, which then verifies
     * the check chosen among those that held there ({@code check}, its place in {@link Outcome#checks}); whole, as the
     * site took it as the base, for one it took the same ({@code check} ignored). Refused for a variant that says
     * nothing, for a way or a walk the site failed (to report, not to test), and when a test of its name verifies
     * something else.
     */
    public SavedTest keep(String siteId, String variantName, int check) {
        Play play = play(siteId);
        Outcome outcome = play.outcomes().stream().filter(o -> o.variant().className().equals(variantName)).findFirst()
                .orElseThrow(() -> new JTestsException(Said.of("variants.unknown", variantName)));
        TestPlan kept = keptPlan(outcome, check);
        // a test of that name kept before, verifying something else: never written over
        boolean taken = library.tests(siteId).stream().anyMatch(test -> test.name().equals(kept.className()));
        if (taken && !samePlan(siteId, kept)) throw new JTestsException(Said.of("variants.nameTaken", kept.className()));
        SavedTest saved = library.save(siteId, kept);
        String suite = play.testName() + "Variants";
        List<TestSuite> suites = library.suites(siteId);
        TestSuite existing = suites.stream().filter(s -> s.name().equals(suite)).findFirst().orElse(null);
        if (existing == null) {
            library.createSuite(siteId, suite, Said.of("variants.suiteTitle", play.testName()).english(), List.of(saved.name()));
        } else if (!existing.tests().contains(saved.name())) {
            List<String> tests = new ArrayList<>(existing.tests());
            tests.add(saved.name());
            library.saveSuite(siteId, suite, existing.title(), tests);
        }
        return saved;
    }

    /**
     * Whether the site's test of that plan's name has that very plan: both on the site's address as it is now, the
     * variant's made from its base's plan as the library gives it.
     */
    private boolean samePlan(String siteId, TestPlan kept) {
        try {
            return library.plan(siteId, kept.className()).equals(kept);
        } catch (JTestsException writtenOrEditedByHand) {
            return false;
        }
    }

    /** The variant's plan as a test keeps it ({@link #keep}). */
    static TestPlan keptPlan(Outcome outcome, int check) {
        TestPlan plan = outcome.variant().plan();
        Verdict verdict = outcome.verdict();
        switch (outcome.keeping()) {
            case WHOLE -> {
                return plan;
            }
            case NO -> throw new JTestsException(whyNotKept(outcome));
            case WITH_A_CHECK -> {
                if (check < 0 || check >= outcome.checks().size()) throw new JTestsException(Said.of("variants.chooseACheck"));
            }
        }
        BrowserStep chosen = outcome.checks().get(check);
        int at = outcome.stepNumber() - plan.firstStepNumber();
        List<PlanStep> steps = new ArrayList<>(plan.steps().subList(0, verdict == Verdict.STEP_NOT_DONE ? at : at + 1));
        // a step that could not be done is gone: the check is a step of its own; else it is the last step's expected result
        if (verdict == Verdict.STEP_NOT_DONE) steps.add(PlanStep.of(chosen));
        else steps.set(at, new PlanStep(steps.get(at).action(), chosen));
        return new TestPlan(plan.className(), plan.request(), plan.url(), plan.origin(), plan.loginSteps(), plan.loginByHand(), plan.start(), steps);
    }

    /** Why a variant cannot be kept as a test. */
    private static Said whyNotKept(Outcome outcome) {
        if (outcome.verdict() == Verdict.UNSURE || outcome.verdict() == Verdict.NOT_ENTERED && outcome.variant().family() == Variant.Family.LIMIT) {
            return Said.of("variants.saysNothing");
        }
        // another way to a step the site does not take, a click that broke it: to be reported, not kept as a test of
        // what the site should do
        return switch (outcome.variant().family()) {
            case ROUTE -> Said.of("variants.wayDoesNotWork");
            case RANDOM -> Said.of("variants.walkBroke");
            // a value taken otherwise, but nothing the page showed there that a test could check
            case LIMIT -> Said.of("variants.nothingToCheck");
        };
    }

    /** The program's end: every play stopped; each closes its browser as it ends. */
    public void close() {
        jobs.stopAll();
    }
}
