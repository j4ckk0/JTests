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
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Random;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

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
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.SiteMapper;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * Plays a test and its variants out of sight, each in a browser of its own, logged in anew with the test's own login
 * steps: the base first, which must pass from end to end — the fields' limits read just before each step that types or
 * chooses, and how the page took each step —, then each variant, step by step, until the site takes it otherwise than
 * the base. What tells it, first, is a step that can no longer be done or a check that no longer holds; before that,
 * a page that is not the base's stops it at once, without waiting for the next step to time out — another page of the
 * site ({@link PageKey}: an id or a query is the same page), status, title or headings, the value typed and the numbers
 * in them aside: a page that says back what was typed, or counts, is the same page. The messages a page shows are kept
 * to be seen, never compared. Where the site took it otherwise, the texts it showed that the base's page did not are
 * offered as checks, each verified there first. Whatever the verdict, the errors the variant's pages had that the
 * base's had not — a script's, a request the server refused — are kept: a site may take a value as it should, and fail
 * behind. Every text read of the site is scrubbed of the login.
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
        /** A random click brought an error: a page served with an error status, a script's error, a request refused. */
        BROKE,
    }

    /**
     * A variant played: how the site took it, at which step (its number), the base's page there and the variant's —
     * null when none was read —, why a step or a check failed (scrubbed; empty when none did), the checks that held
     * there and not on the base's page, to choose from: what a test of that variant would verify; and the errors its
     * pages had that the base's had not, up to there.
     */
    public record Outcome(Variant variant, Verdict verdict, int stepNumber, PageReaction base, PageReaction seen, String why,
            List<BrowserStep> checks, List<String> errors) {
        public Outcome {
            checks = List.copyOf(checks);
            errors = List.copyOf(errors);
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

    /** The fewest characters a text a check looks for has: fewer may be found anywhere. */
    static final int MIN_CHECKED = 8;

    private final Browsers browsers;
    private final Credentials login;

    /** {@code login}: the site's, which the test's login steps type; never shown, every text read scrubbed of it. */
    public VariantPlayer(Browsers browsers, Credentials login) {
        this.browsers = Objects.requireNonNull(browsers);
        this.login = Objects.requireNonNull(login);
    }

    /**
     * Plays the base, then each of its variants — its limit values ({@link LimitVariants}), then its other routes
     * ({@link RouteVariants}) —, the job's stop asked looked at between plays: the variants played until then are
     * answered. Refused for a test logged in by hand, which nobody logs in out of sight, and for a base that fails: its
     * variants would say nothing.
     */
    public List<Outcome> playVariants(TestPlan plan, StoppableWork job, Progress progress) throws BrowserException {
        Base base = playBase(plan, job);
        List<Variant> variants = new ArrayList<>(LimitVariants.of(plan, base.limits()));
        variants.addAll(RouteVariants.of(plan, base.limits(), base.reactions()));
        List<Integer> walks = walksFrom(base);
        int of = variants.size() + walks.size();
        List<Outcome> outcomes = new ArrayList<>();
        progress.played(0, of);
        for (Variant variant : variants) {
            if (job.stopAsked()) break;
            outcomes.add(play(base, variant, job));
            progress.played(outcomes.size(), of);
        }
        int played = outcomes.size();
        for (int from : walks) {
            if (job.stopAsked()) break;
            Outcome walked = wander(base, from, job);
            if (walked != null) outcomes.add(walked);
            progress.played(++played, of);
        }
        return outcomes;
    }

    /** The base played from end to end, its limits and reactions read: refused, as {@link #playVariants} says. */
    public Base playBase(TestPlan plan, StoppableWork job) throws BrowserException {
        if (plan.loginByHand()) throw new JTestsException(Said.of("variants.loginByHand"));
        // a login typed with none given would fail at its first field, and say the test fails
        boolean typesTheLogin = plan.loginSteps().stream().anyMatch(step -> step.value() != null && step.value().contains("{{"));
        if (typesTheLogin && login.isEmpty()) throw new JTestsException(Said.of("variants.needsLogin"));
        Map<Integer, FieldLimits> limits = new HashMap<>();
        Map<Integer, PageReaction> reactions = new HashMap<>();
        Browser browser = job.waitFor(() -> browsers.launch(false));
        try {
            int number = TestPlan.OPEN_STEP;
            try {
                // the page the test starts from: the one a route variant's first step goes on from
                reactions.put(plan.firstStepNumber() - 1, scrubbed(job.waitFor(() -> open(browser, plan))));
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
        BrowserStep changedAction = plan.steps().get(changed - plan.firstStepNumber()).action();
        // a limit's pages may say back the values typed; a route types none
        Comparison compared = variant.family() == Variant.Family.LIMIT ? new Comparison(plan.origin(), baseValue, changedAction.value())
                : new Comparison(plan.origin());
        Browser browser = job.waitFor(() -> browsers.launch(false));
        try {
            try {
                job.waitFor(() -> open(browser, plan));
            } catch (BrowserException failed) {
                return compared.outcome(variant, Verdict.UNSURE, TestPlan.OPEN_STEP, null, null, login.scrub(failed.getMessage()), List.of());
            }
            for (int index = 0; index < plan.steps().size(); index++) {
                int number = plan.stepNumber(index);
                PlanStep step = plan.steps().get(index);
                PageReaction expected = base.reactions().get(number);
                if (number == changed && RouteVariants.KEYBOARD.equals(variant.kind())) {
                    BrowserStep button = base.plan().steps().get(index).action();
                    if (!sendsWithEnter(job.waitFor(browser::outline), step.action().target(), button.target())) {
                        return compared.outcome(variant, Verdict.UNSURE, number, expected, null, "The field is not in the form that button sends", List.of());
                    }
                }
                try {
                    job.waitFor(() -> perform(browser, step.action()));
                } catch (BrowserException failed) {
                    String why = login.scrub(failed.getMessage());
                    if (number < changed) return compared.outcome(variant, Verdict.UNSURE, number, expected, null, why, List.of());
                    // a value the field would not take says nothing of the site; another way that cannot be taken is a way that does not work
                    if (number == changed && variant.family() == Variant.Family.LIMIT) {
                        return compared.outcome(variant, Verdict.NOT_ENTERED, number, expected, null, why, List.of());
                    }
                    PageReaction seen = compared.seen(expected, scrubbed(job.waitFor(browser::reaction)));
                    return compared.outcome(variant, Verdict.STEP_NOT_DONE, number, expected, seen, why, checks(browser, job, expected, seen, changedAction.target()));
                }
                if (number == changed && changedAction.action() == StepAction.FILL
                        && !job.waitFor(() -> browser.holds(changedAction.target(), changedAction.value()))) {
                    return compared.outcome(variant, Verdict.NOT_ENTERED, number, expected, null, "", List.of());
                }
                PageReaction seen = scrubbed(job.waitFor(browser::reaction));
                if (number >= changed) compared.seen(expected, seen);
                if (number >= changed && expected != null && !compared.samePage(expected, seen)) {
                    return compared.outcome(variant, Verdict.DIFFERS, number, expected, seen, "", checks(browser, job, expected, seen, changedAction.target()));
                }
                if (step.expected() != null) {
                    try {
                        job.waitFor(() -> perform(browser, step.expected()));
                    } catch (BrowserException failed) {
                        // the changed step's own check may look for the value the base typed: not the site's doing
                        boolean echo = number == changed && step.expected().value() != null && baseValue != null && !baseValue.isEmpty()
                                && step.expected().value().contains(baseValue);
                        if (!echo) {
                            Verdict verdict = number < changed ? Verdict.UNSURE : Verdict.CHECK_FAILED;
                            return compared.outcome(variant, verdict, number, expected, seen, login.scrub(failed.getMessage()),
                                    verdict == Verdict.UNSURE ? List.of() : checks(browser, job, expected, seen, changedAction.target()));
                        }
                    }
                }
            }
            return compared.outcome(variant, Verdict.SAME, plan.stepNumber(plan.steps().size() - 1), null, null, "", List.of());
        } finally {
            browser.close();
        }
    }

    /** How many random clicks a walk makes at most. */
    static final int WALK = 6;
    /** How many walks a test's variants take at most, each from another page the test reaches. */
    static final int WALKS = 3;
    /**
     * How a control a walk may click reads in the page outline: {@code button "Save"}. Never a box, a choice or a
     * switch: a page of settings may keep it as soon as it changes.
     */
    private static final Pattern CONTROL = Pattern.compile("(button|tab) \"(.+)\"");
    /**
     * What a walk never clicks when its name says it anywhere — "Yes, delete", "Close the account" —, beside the way
     * out of the session ({@link SiteMapper#risky}): what destroys, empties, undoes or ends something. A button wrongly
     * left costs the walk nothing.
     */
    static final Pattern DESTROYS = Pattern.compile("(?iu)(^|\\W)(delete|remove|reset|clear|empty|erase|destroy|purge|wipe|cancel|"
            + "unsubscribe|deactivate|disable|revoke|terminate|close\\s+(my\\s+|the\\s+|your\\s+)?account|discard|drop|"
            + "supprimer|effacer|vider|annuler|r[ée]silier|d[ée]sactiver|r[ée]voquer|d[ée]sabonner|fermer\\s+(mon\\s+|le\\s+|votre\\s+)?compte)(\\W|$)");

    /**
     * Where the random walks start: after the steps that reached a page of their own — the test's first page counted,
     * by the index before its first step's, -1 —, spread over the test, {@link #WALKS} at most.
     */
    static List<Integer> walksFrom(Base base) {
        TestPlan plan = base.plan();
        List<Integer> reached = new ArrayList<>();
        for (int index = -1; index < plan.steps().size(); index++) {
            PageReaction page = base.reactions().get(plan.firstStepNumber() + index);
            if (page != null && (index < 0 || page.status() != 0)) reached.add(index);
        }
        if (reached.size() <= WALKS) return reached;
        List<Integer> spread = new ArrayList<>();
        for (int i = 0; i < WALKS; i++) spread.add(reached.get(i * (reached.size() - 1) / (WALKS - 1)));
        return spread.stream().distinct().toList();
    }

    /**
     * A random walk: the base's steps up to {@code from} (its index; -1 for the test's first page), then up to
     * {@link #WALK} clicks, each on a link of the site or a button the page shows, chosen at random — never a way out
     * of the session nor one that deletes or undoes ({@link SiteMapper#risky}) —, until one brings an error: a page
     * served with an error status, a script's error, a request the server refused. A variant made of the steps it took,
     * named and seeded by where it starts: the same walk each time the test is the same. It ends where the site does, or
     * where nothing is left to click; null when it could click nothing at all, which says nothing.
     */
    public Outcome wander(Base base, int from, StoppableWork job) throws BrowserException {
        TestPlan plan = base.plan();
        int first = plan.stepNumber(from + 1);
        String name = LimitVariants.nameOf(plan.className(), first, RANDOM, List.of());
        Random random = new Random(name.hashCode());
        List<PlanStep> steps = new ArrayList<>(plan.steps().subList(0, from + 1));
        Comparison compared = new Comparison(plan.origin());
        // what the site does wrong on every page the test shows — a script's error, a request refused — is not this walk's finding
        PageReaction known = knownErrors(base);
        Browser browser = job.waitFor(() -> browsers.launch(false));
        PageReaction seen = null;
        try {
            try {
                job.waitFor(() -> open(browser, plan));
                for (PlanStep step : steps) {
                    job.waitFor(() -> perform(browser, step.action()));
                    if (step.expected() != null) job.waitFor(() -> perform(browser, step.expected()));
                }
                seen = job.waitFor(browser::reaction);
            } catch (BrowserException failed) {
                return compared.outcome(walk(plan, name, first, steps), Verdict.UNSURE, first - 1, null, null, login.scrub(failed.getMessage()), List.of());
            }
            int taken = steps.size();
            // what was clicked on a page, which kept it — a form the browser would not send —, is not clicked there again
            Map<String, Set<BrowserStep>> clicked = new HashMap<>();
            for (int click = 0; click < WALK && !job.stopAsked(); click++) {
                Set<BrowserStep> here = clicked.computeIfAbsent(Objects.toString(PageKey.of(plan.origin(), seen.url())), key -> new HashSet<>());
                List<BrowserStep> choices;
                try {
                    choices = new ArrayList<>(choices(job.waitFor(browser::outline), plan.origin()));
                } catch (BrowserException unread) {
                    break;
                }
                choices.removeAll(here);
                BrowserStep chosen = null;
                // an element that has gone, or that several share, is not clicked: another is
                for (int attempt = 0; attempt < 3 && chosen == null && !choices.isEmpty(); attempt++) {
                    BrowserStep candidate = choices.remove(random.nextInt(choices.size()));
                    try {
                        job.waitFor(() -> perform(browser, candidate));
                        chosen = candidate;
                    } catch (BrowserException notClicked) {
                        // the next one
                    }
                }
                if (chosen == null) break;
                here.add(chosen);
                steps.add(PlanStep.of(chosen));
                seen = compared.seen(known, scrubbed(job.waitFor(browser::reaction)));
                if (seen.status() >= 400) compared.error("Page served with status " + seen.status() + ": " + pathOf(seen.url()));
                if (compared.hasErrors()) {
                    return compared.outcome(walk(plan, name, first, steps), Verdict.BROKE, plan.stepNumber(steps.size() - 1), null, seen, "", List.of());
                }
                // off the site, nothing is the site's: the walk ends
                if (PageKey.of(plan.origin(), seen.url()) == null) break;
            }
            if (steps.size() == taken) return null;
            return compared.outcome(walk(plan, name, first, steps), Verdict.SAME, plan.stepNumber(steps.size() - 1), null, seen, "", List.of());
        } finally {
            browser.close();
        }
    }

    /** The kind of a random walk's variant. */
    public static final String RANDOM = "random";

    private static Variant walk(TestPlan plan, String name, int first, List<PlanStep> steps) {
        return new Variant(name, first, Variant.Family.RANDOM, RANDOM,
                new TestPlan(name, plan.request(), plan.url(), plan.origin(), plan.loginSteps(), plan.loginByHand(), plan.start(), steps));
    }

    /** What a walk may click on that page: its links to the site's pages and its buttons, none that leaves the session or deletes. */
    static List<BrowserStep> choices(Browser.PageOutline outline, URI origin) {
        List<BrowserStep> choices = new ArrayList<>();
        for (Browser.OutlineLink link : outline.links()) {
            String name = link.name().strip();
            if (!link.visible() || name.isEmpty() || PageKey.of(origin, link.address()) == null || never(name, link.href())) continue;
            choices.add(new BrowserStep(StepAction.CLICK, Target.role("link", name), null, "Click “" + name + "”"));
        }
        for (String control : outline.controls()) {
            Matcher read = CONTROL.matcher(control);
            if (!read.matches() || never(read.group(2), "")) continue;
            choices.add(new BrowserStep(StepAction.CLICK, Target.role(read.group(1), read.group(2)), null, "Click “" + read.group(2) + "”"));
        }
        return choices.stream().distinct().toList();
    }

    /**
     * Whether the Enter key in that field sends the form that button sends: a form of the page holds the field, and the
     * button is the one that sends it — not a button that goes elsewhere by a script, nor another form's.
     */
    static boolean sendsWithEnter(Browser.PageOutline outline, Target field, Target button) {
        if (field == null || field.text() == null || button == null || button.text() == null) return false;
        String sends = "button \"" + button.text().replace('"', '\'') + "\"";
        String named = " \"" + field.text().replace('"', '\'') + "\"";
        return outline.forms().stream().anyMatch(form -> sends.equals(form.submit())
                && form.fields().stream().anyMatch(each -> each.control().endsWith(named)));
    }

    /** Whether a walk never clicks that link or button. */
    private static boolean never(String name, String href) {
        return SiteMapper.risky(name, href) || DESTROYS.matcher(name).find() || DESTROYS.matcher(href == null ? "" : href).find();
    }

    /** The errors of the base's play, every page of it: those the site has whichever way it is used. */
    private static PageReaction knownErrors(Base base) {
        Set<String> scripts = new LinkedHashSet<>(), requests = new LinkedHashSet<>();
        for (PageReaction page : base.reactions().values()) {
            scripts.addAll(page.scriptErrors());
            requests.addAll(page.failedRequests());
        }
        return new PageReaction("", 0, "", List.of(), List.of(), List.of(), List.of(), List.of(), List.copyOf(scripts), List.copyOf(requests));
    }

    private static String pathOf(String url) {
        try {
            return Objects.toString(URI.create(url).getRawPath(), url);
        } catch (IllegalArgumentException unreadable) {
            return url;
        }
    }

    /**
     * How a variant's pages are compared with the base's: on the site's own terms ({@link PageKey}), the values each
     * typed in the changed field and the numbers taken out of their titles and headings; and the errors the variant's
     * pages had that the base's had not, gathered as it goes.
     */
    static final class Comparison {
        private static final Pattern NUMBERS = Pattern.compile("\\d+");
        private static final Pattern SPACES = Pattern.compile("\\s+");
        private final URI origin;
        private final List<String> typed;
        private final Set<String> errors = new LinkedHashSet<>();

        Comparison(URI origin, String... typed) {
            this.origin = origin;
            this.typed = Stream.of(typed).filter(value -> value != null && !value.isBlank()).map(String::strip).toList();
        }

        /** Whether it is the same page as the base's: its key on the site, its status, its title and headings as {@link #plain}. */
        boolean samePage(PageReaction base, PageReaction seen) {
            return Objects.equals(key(base.url()), key(seen.url())) && base.status() == seen.status()
                    && plain(base.title()).equals(plain(seen.title())) && plain(base.headings()).equals(plain(seen.headings()));
        }

        /** The page's key on the site, a numbered page's that of its family: {@code /transfers/57} and {@code /transfers/58} are one. */
        private String key(String url) {
            String key = origin == null ? null : PageKey.of(origin, url);
            if (key == null) return url;
            String family = PageKey.family(key);
            return family == null ? key : family;
        }

        /** A text without the values typed — a word of its own, never inside another — nor its numbers, its spaces made one. */
        String plain(String text) {
            String plain = text;
            for (String value : typed) {
                plain = plain.replaceAll("(?<![\\p{L}\\p{N}])" + Pattern.quote(value) + "(?![\\p{L}\\p{N}])", " ");
            }
            plain = NUMBERS.matcher(plain).replaceAll("0");
            return SPACES.matcher(plain).replaceAll(" ").strip();
        }

        private List<String> plain(List<String> texts) {
            return texts.stream().map(this::plain).toList();
        }

        /** The variant's page, its errors the base's page had not at that step kept; answered as it is. */
        PageReaction seen(PageReaction base, PageReaction seen) {
            for (String error : seen.scriptErrors()) if (base == null || !base.scriptErrors().contains(error)) errors.add(error);
            for (String failed : seen.failedRequests()) if (base == null || !base.failedRequests().contains(failed)) errors.add(failed);
            return seen;
        }

        void error(String error) { errors.add(error); }

        boolean hasErrors() { return !errors.isEmpty(); }

        Outcome outcome(Variant variant, Verdict verdict, int stepNumber, PageReaction base, PageReaction seen, String why, List<BrowserStep> checks) {
            return new Outcome(variant, verdict, stepNumber, base, seen, why, checks, List.copyOf(errors));
        }
    }

    /**
     * The site opened anew, not logged in, then the test's login steps and the page it starts from, as Demo does: the
     * page then, read so that what opening and the login did is not taken for a step's.
     */
    private PageReaction open(Browser browser, TestPlan plan) throws BrowserException {
        browser.openForLoginByHand(plan.url(), login);
        for (BrowserStep step : plan.loginSteps()) browser.perform(step);
        if (plan.start() != null) browser.perform(plan.start());
        return browser.reaction();
    }

    private static Void perform(Browser browser, BrowserStep step) throws BrowserException {
        browser.perform(step);
        return null;
    }

    private static boolean typesOrChooses(BrowserStep step) {
        return (step.action() == StepAction.FILL || step.action() == StepAction.SELECT) && step.target() != null;
    }

    /**
     * The checks a test of the variant could make there, each verified on the page first: a message or a heading the
     * base's page did not show is visible; and, when the page shows none but kept a field the browser refuses, the
     * changed field is still there — the form was not sent.
     */
    private List<BrowserStep> checks(Browser browser, StoppableWork job, PageReaction base, PageReaction seen, Target field) {
        if (seen == null) return List.of();
        List<BrowserStep> candidates = new ArrayList<>();
        for (int i = 0; i < seen.messages().size(); i++) {
            String text = seen.messages().get(i);
            if (base != null && base.messages().contains(text)) continue;
            // a number may be another the next time — an order's, a date —: the message's words without it come first,
            // looked for in its element
            String words = withoutNumbers(text);
            if (!words.equals(text) && i < seen.messageElements().size()) {
                candidates.add(new BrowserStep(StepAction.EXPECT_TEXT, Target.of(Target.Kind.CSS, seen.messageElements().get(i)), words,
                        "The page says “" + words + "”"));
            }
            candidates.add(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, text), null, "“" + text + "” is shown"));
        }
        for (String text : seen.headings()) {
            if (base == null || !base.headings().contains(text)) {
                candidates.add(new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(Target.Kind.TEXT, text), null, "“" + text + "” is shown"));
            }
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

    /** The longest part of a text between its numbers, when it holds some and that part says enough; the text otherwise. */
    static String withoutNumbers(String text) {
        String longest = "";
        for (String part : text.split("[\\p{N}#]+")) {
            String kept = part.strip();
            if (kept.length() > longest.length()) longest = kept;
        }
        return longest.length() >= MIN_CHECKED && !longest.equals(text.strip()) ? longest : text;
    }

    private PageReaction scrubbed(PageReaction reaction) {
        return new PageReaction(login.scrub(reaction.url()), reaction.status(), login.scrub(reaction.title()), scrubbed(reaction.headings()),
                scrubbed(reaction.messages()), reaction.messageElements(), scrubbed(reaction.invalidFields()), scrubbed(reaction.dialogs()), scrubbed(reaction.scriptErrors()),
                scrubbed(reaction.failedRequests()));
    }

    private List<String> scrubbed(List<String> texts) {
        return texts.stream().map(login::scrub).toList();
    }
}
