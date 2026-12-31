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

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.IntConsumer;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.WebAddress;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.PageOutline;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.sitemap.MapTests.Choose;
import org.jtools.jtests.core.sitemap.MapTests.Control;
import org.jtools.jtests.core.sitemap.MapTests.Follow;
import org.jtools.jtests.core.sitemap.MapTests.Heading;
import org.jtools.jtests.core.sitemap.MapTests.Kind;
import org.jtools.jtests.core.sitemap.MapTests.Move;
import org.jtools.jtests.core.sitemap.MapTests.Open;
import org.jtools.jtests.core.sitemap.MapTests.Press;
import org.jtools.jtests.core.sitemap.MapTests.Shown;
import org.jtools.jtests.core.sitemap.MapTests.StillAsks;
import org.jtools.jtests.core.sitemap.MapTests.Suggestion;
import org.jtools.jtests.core.sitemap.MapTests.Tick;
import org.jtools.jtests.core.sitemap.MapTests.Title;
import org.jtools.jtests.core.sitemap.MapTests.Type;
import org.jtools.jtests.core.sitemap.MapTests.Typed;
import org.jtools.jtests.core.sitemap.OutlineReading;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.InvalidStepException;
import org.jtools.jtests.core.step.RunNumber;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.StepJson;
import org.jtools.jtests.core.step.StepParser;
import org.jtools.jtests.core.step.Target;

/**
 * Makes the tests a site's map suggests ({@link org.jtools.jtests.core.sitemap.MapTests}), no model asked: each done
 * on the site, out of sight, in a browser of its own logged in anew, every element found by its name in the map. A
 * test is made only when every move works, each link leads to the page the map says, and what the test checks is not
 * there before its last move and is there after: a check that holds whatever the site does tests nothing. Anything else
 * is answered with why, never repaired with a check the map does not hold: when what tells a page best is gone — a
 * heading may name the day —, the next thing the map says of it is looked for. A suggestion that only opens pages is
 * done with the site's writes stopped, as the map was made: a link may do something rather than lead somewhere. One that
 * sends a form has them stopped on its way there, then opens the form's page again, for the page to be whole. One
 * builder makes a site's tests, in the map's order: a required field left empty is tested only once the same form, complete, was taken and no
 * longer showed that field. Its check, that the field is still asked, then tells a form refused from one taken; it held
 * before the form was sent, and does not tell a refusal from a button that does nothing.
 */
public final class MapTestBuilder {

    /** A suggestion done: its test, or null with why there is none. */
    public record Outcome(TestPlan plan, Said why) {}

    /** Why a suggestion makes no test. */
    private static final class NotBuilt extends Exception {
        private final transient Said why;

        NotBuilt(String key, Object... values) {
            super(key);
            why = Said.of(key, values);
        }
    }

    private final Browsers browsers;
    private final URI address;
    private final Credentials login;
    private final OutlineReading reading;
    /** Leaves a site that takes no login for now alone that many seconds; a stop ends it with an exception of its own. */
    private final IntConsumer leaveAlone;
    /** The fields still in view once each form was taken, by its page and its button. */
    private final Map<String, List<String>> afterTaken = new HashMap<>();

    public MapTestBuilder(Browsers browsers, URI address, Credentials login, IntConsumer leaveAlone) {
        this.browsers = browsers;
        this.address = address;
        this.login = login;
        this.reading = new OutlineReading(login);
        this.leaveAlone = leaveAlone;
    }

    /** The suggestion done on the site and written as a test of that class name, or why it is none. */
    public Outcome build(Suggestion suggestion, String className) {
        // a form a field is missing from is sent all the same: whether the site refuses it is the test
        boolean readsOnly = !suggestion.writes() && suggestion.kind() != Kind.REQUIRED;
        try (Browser browser = browsers.launchToMap()) {
            return new Outcome(new Play(browser, suggestion, readsOnly).run(className), Said.NOTHING);
        } catch (NotBuilt none) {
            return new Outcome(null, none.why.scrubbed(login::scrub));
        } catch (LoginLimit.GivenUp limited) {
            return new Outcome(null, limited.said());
        } catch (BrowserException failed) {
            return new Outcome(null, Said.of("mapTests.failed", login.scrub(String.valueOf(failed.getMessage()))));
        }
    }

    /** One suggestion, done from its start to its end. */
    private final class Play {
        private final Browser browser;
        private final Suggestion suggestion;
        private final boolean readsOnly;
        /** The moves as they were done: a link may have been found otherwise than by its name. */
        private final List<Move> moves = new ArrayList<>();
        private final List<PlanStep> steps = new ArrayList<>();
        /** What was typed, by its field. */
        private final Map<Target, String> typed = new LinkedHashMap<>();
        /** What is typed for a value the field has no room for, by that value. */
        private final Map<String, String> cut = new HashMap<>();
        /** What the last check made looks for. */
        private Shown checked;
        private URI origin;

        Play(Browser browser, Suggestion suggestion, boolean readsOnly) {
            this.browser = browser;
            this.readsOnly = readsOnly;
            this.suggestion = suggestion;
            this.checked = suggestion.shown();
        }

        TestPlan run(String className) throws BrowserException, NotBuilt {
            Browser.Login done = login.isEmpty() ? browser.open(address, login) : openAndLogIn();
            if (!done.loggedIn() || login.isEmpty() && browser.asksForLogin()) throw new NotBuilt("mapTests.noLogin");
            boolean onItsWay = !readsOnly && suggestion.moves().getFirst() instanceof Follow;
            // what a page sends on its own as it is opened by its address goes; once a link is clicked, reads only
            if (readsOnly || onItsWay) browser.onlyReadOnceOpened();
            String here = browser.outline().url();
            origin = WebAddress.originOf(URI.create(here));
            if (!suggestion.start().equals(key(here))) throw new NotBuilt("mapTests.startsElsewhere", suggestion.start(), String.valueOf(key(here)));
            BrowserStep start = URI.create(here).equals(address) ? null
                    : new BrowserStep(StepAction.NAVIGATE, null, login.scrub(here), "Go where the test starts.");
            for (Move move : suggestion.moves()) {
                if (onItsWay && !(move instanceof Follow)) {
                    arrive();
                    onItsWay = false;
                }
                moves.add(move);
                switch (move) {
                    case Follow follow -> follow(follow);
                    case Open open -> steps.add(PlanStep.of(done(StepAction.CLICK, one("button", open.button()), null, "Click “" + open.button() + "”.")));
                    case Type type -> type(type);
                    case Tick tick -> put(new BrowserStep(StepAction.TICK, one(tick.role(), tick.field()), null, "Tick “" + tick.field() + "”."));
                    case Choose choose -> choose(choose);
                    case Press press -> press(press);
                }
            }
            return new TestPlan(className, suggestion.done(moves).request(checked), address, origin, done.steps(), false, start, stored());
        }

        /** The site opened and logged in to, again once it takes logins again when it refused this one by {@link LoginLimit}'s rule. */
        private Browser.Login openAndLogIn() throws BrowserException {
            Browser.Login[] done = {null};
            for (int waits = 0; ; waits++) {
                int seconds = LoginLimit.attemptOpening(browser, () -> {
                    done[0] = browser.open(address, login);
                    // a login form drawn after the page was taken as having none
                    if (done[0].loggedIn() && done[0].steps().isEmpty() && browser.asksForLogin()) done[0] = browser.logIn(login);
                });
                if (seconds == 0) return done[0];
                if (LoginLimit.givesUp(seconds, waits)) throw new LoginLimit.GivenUp(seconds);
                leaveAlone.accept(seconds);
            }
        }

        /** At the form's page: opened again with the site's writes let through, as the test will find it. */
        private void arrive() throws BrowserException, NotBuilt {
            String there = browser.outline().url();
            browser.letWrite();
            leadsTo(browser.visit(URI.create(there)), key(there));
        }

        private void follow(Follow follow) throws BrowserException, NotBuilt {
            PageOutline before = browser.outline();
            List<Shown> telling = follow.shown() == null ? List.of() : telling(before, follow.shown(), follow.others());
            List<Target> links = links(follow);
            if (links.isEmpty() && !follow.menu().isEmpty()) {
                BrowserStep opened = done(StepAction.CLICK, first(browser.called("", follow.menu()), follow.menu()), null, "Open the menu “" + follow.menu() + "”.");
                links = links(follow);
                if (links.isEmpty()) throw new NotBuilt("mapTests.notFound", follow.link());
                BrowserStep shown = new BrowserStep(StepAction.EXPECT_VISIBLE, scrubbed(links.getFirst()), null, "Check the menu shows “" + follow.link() + "”.");
                browser.perform(shown);
                steps.add(new PlanStep(opened, shown));
            }
            if (links.isEmpty()) throw new NotBuilt("mapTests.notFound", follow.link());
            boolean byAddress = moves.getLast() instanceof Follow last && last.link().isEmpty();
            browser.takeRefusedWrites();
            BrowserStep click = done(StepAction.CLICK, links.getFirst(), null, byAddress ? "Click the link to " + follow.to() + "." : "Click the link “" + follow.link() + "”.");
            PageOutline after = browser.outline();
            if (Objects.equals(key(before.url()), key(after.url()))) {
                throw new NotBuilt(browser.takeRefusedWrites().isEmpty() ? "mapTests.staysThere" : "mapTests.actsInstead", follow.link(), follow.to());
            }
            leadsTo(after, follow.to());
            steps.add(new PlanStep(click, follow.shown() == null ? null : check(telling)));
        }

        /**
         * What finds the link: its name; or where it leads, when one address alone in view does. A name with a number
         * often tells a state — "Build 7, 2 h ago" —, which the map read once: the page has another by now, or will
         * have when the test runs. An address with a query is no better: it may hold what changes at each visit.
         */
        private List<Target> links(Follow follow) throws BrowserException {
            List<Target> named = browser.called("link", follow.link());
            if (follow.to().endsWith("?…") || !named.isEmpty() && follow.link().chars().noneMatch(Character::isDigit)) return named;
            List<String> addresses = browser.outline().links().stream().filter(link -> link.visible() && !link.href().isBlank() && follow.to().equals(key(link.address())))
                    .map(OutlineLink::href).distinct().toList();
            if (addresses.size() != 1) return named;
            Target byAddress = Target.of(Target.Kind.CSS, "a[href=\"" + addresses.getFirst().replace("\\", "\\\\").replace("\"", "\\\"") + "\"]:visible");
            if (browser.count(byAddress) != 1) return named;
            moves.set(moves.size() - 1, follow.byAddress());
            return List.of(byAddress);
        }

        private void type(Type type) throws BrowserException, NotBuilt {
            Target field = one(type.role(), type.field());
            String value;
            try {
                value = FieldValue.of(type.value(), browser.kindOf(field), "");
            } catch (InvalidStepException unfit) {
                throw new NotBuilt("mapTests.fieldRefuses", type.field(), type.value());
            }
            value = within(browser.limits(field).maxLength(), value);
            cut.put(type.value(), value);
            typed.put(field, value);
            put(new BrowserStep(StepAction.FILL, field, value, "Type “" + value + "” in “" + type.field() + "”."));
        }

        /** The value, cut to what the field takes: the run's number stays whole at its end, while there is room for it. */
        private static String within(int most, String value) {
            boolean numbered = value.endsWith(BrowserStep.RUN);
            String words = numbered ? value.substring(0, value.length() - BrowserStep.RUN.length()) : value;
            int length = value.contains(BrowserStep.RUN) ? value.length() - BrowserStep.RUN.length() + RunNumber.DIGITS : value.length();
            if (most <= 0 || length <= most) return value;
            if (numbered && most > RunNumber.DIGITS) return words.substring(0, most - RunNumber.DIGITS) + BrowserStep.RUN;
            String plain = value.replace("-" + BrowserStep.RUN, "");
            return plain.length() <= most ? plain : plain.substring(0, most);
        }

        /** The first option the list does not already show: the one it shows is often "Choose…". */
        private void choose(Choose choose) throws BrowserException, NotBuilt {
            Target list = one(choose.role(), choose.field());
            for (String option : browser.limits(list).options()) {
                if (option.isBlank() || browser.holds(list, option)) continue;
                String chosen = login.scrub(option);
                put(new BrowserStep(StepAction.SELECT, list, chosen, "Choose “" + chosen + "” in “" + choose.field() + "”."));
                return;
            }
            throw new NotBuilt("mapTests.noOption", choose.field());
        }

        /** A step on a field done, and checked: the field holds what was put in it, unless the site writes it its own way. */
        private void put(BrowserStep step) throws BrowserException {
            BrowserStep pressed = browser.pressed(step);
            browser.perform(pressed);
            BrowserStep check = FieldCheck.of(pressed, browser, "");
            if (check != null) {
                try {
                    browser.perform(check);
                } catch (BrowserException otherwise) {
                    check = null;
                }
            }
            steps.add(new PlanStep(pressed, check));
        }

        private void press(Press press) throws BrowserException, NotBuilt {
            PageOutline before = browser.outline();
            boolean still = suggestion.shown() instanceof StillAsks;
            String form = suggestion.page() + " " + press.button();
            List<String> left = afterTaken.get(form);
            if (still && left == null) throw new NotBuilt("mapTests.formNotTaken");
            if (still && left.contains(fieldOf(suggestion.shown()))) throw new NotBuilt("mapTests.cannotTell");
            List<Shown> telling = still ? List.of(suggestion.shown()) : telling(before, suggestion.shown(), press.others());
            BrowserStep click = done(StepAction.CLICK, one("button", press.button()), null, "Click “" + press.button() + "”.");
            PageOutline after = browser.outline();
            if (!press.to().isEmpty() && !still) leadsTo(after, press.to());
            // a form the site refuses is shown again, with what was typed: a message may well repeat it
            if (suggestion.writes() && refused()) throw new NotBuilt("mapTests.refused", String.join(", ", browser.reaction().invalidFields()));
            if (still && !Objects.equals(key(before.url()), key(after.url()))) throw new NotBuilt("mapTests.wrongPage", String.valueOf(key(after.url())), String.valueOf(key(before.url())));
            steps.add(new PlanStep(click, check(telling)));
            if (suggestion.kind() == Kind.FORM) afterTaken.put(form, after.controls().stream().map(reading::control).toList());
        }

        /** Whether a field still holds what was typed, or says it is wrong. */
        private boolean refused() throws BrowserException {
            if (!browser.reaction().invalidFields().isEmpty()) return true;
            for (Map.Entry<Target, String> field : typed.entrySet()) {
                if (browser.count(field.getKey()) == 1 && browser.holds(field.getKey(), field.getValue())) return true;
            }
            return false;
        }

        private void leadsTo(PageOutline page, String to) throws NotBuilt {
            if (!to.equals(key(page.url()))) throw new NotBuilt("mapTests.wrongPage", String.valueOf(key(page.url())), to);
        }

        /** What tells that the move was done, best first: what is asked, or what may stand for it, that this page does not show yet. */
        private List<Shown> telling(PageOutline before, Shown shown, List<Shown> others) throws BrowserException, NotBuilt {
            List<Shown> telling = new ArrayList<>();
            if (!shows(before, shown)) telling.add(shown);
            for (Shown other : others) if (!shows(before, other)) telling.add(other);
            if (telling.isEmpty()) throw new NotBuilt("mapTests.shownBefore", shown.said());
            return telling;
        }

        /** Whether the page shows that already: read as the map reads a page. */
        private boolean shows(PageOutline page, Shown shown) throws BrowserException {
            return switch (shown) {
                case Heading heading -> page.headings().stream().map(reading::text)
                        .anyMatch(one -> one.toLowerCase(Locale.ROOT).contains(heading.text().toLowerCase(Locale.ROOT)));
                case Title title -> reading.text(page.title()).equals(title.text());
                case Control control -> page.controls().stream().map(reading::control).anyMatch(fieldOf(control)::equals);
                case StillAsks asks -> page.controls().stream().map(reading::control).anyMatch(fieldOf(asks)::equals);
                case Typed values -> {
                    for (String value : typed(values)) if (browser.count(textOf(value)) > 0) yield true;
                    yield false;
                }
            };
        }

        /** Those values as they were typed: a field may have no room for all of one. */
        private List<String> typed(Typed values) { return values.values().stream().map(value -> cut.getOrDefault(value, value)).toList(); }

        /** The check of the first of these the page shows, which holds now. */
        private BrowserStep check(List<Shown> telling) throws BrowserException, NotBuilt {
            for (Shown shown : telling) {
                BrowserStep check = checkOf(shown);
                if (check == null) continue;
                try {
                    browser.perform(check);
                } catch (BrowserException doesNotHold) {
                    continue;
                }
                checked = shown;
                return check;
            }
            throw new NotBuilt("mapTests.notShown", telling.getFirst().said());
        }

        /** The check that the page shows that; null when it shows none that a test finds again. */
        private BrowserStep checkOf(Shown shown) throws BrowserException {
            return switch (shown) {
                case Heading heading -> ofText("heading", heading.text());
                case Control control -> ofText(control.role(), control.name());
                case StillAsks asks -> ofText(asks.role(), asks.field());
                case Title title -> {
                    String now = browser.outline().title();
                    // the title now, whole, but only when it is the one the map says
                    yield !reading.text(now).equals(title.text()) ? null
                            : new BrowserStep(StepAction.EXPECT_TITLE, null, login.scrub(now.strip()), "Check the page's title is “" + title.text() + "”.");
                }
                case Typed values -> {
                    BrowserStep found = null;
                    for (String value : typed(values)) {
                        if (found == null && browser.count(textOf(value)) > 0) {
                            Target alone = Target.of(Target.Kind.TEXT, value);
                            boolean own = browser.count(alone) == 1 && !browser.kindOf(alone).tag().equals("textarea");
                            found = new BrowserStep(StepAction.EXPECT_VISIBLE, own ? alone : textOf(value), null, "Check the page shows “" + value + "”.");
                        }
                    }
                    yield found;
                }
            };
        }

        /**
         * The check of an element by its name: a target that does not say that name — a field's {@code input[name="q"]} —
         * may find another on the page before, and the check would have held there. None by its name: a heading's or a
         * button's text is checked where it is; a field's is not checked at all.
         */
        private BrowserStep ofText(String role, String name) throws BrowserException {
            List<Target> found = browser.called(role, name);
            if (found.isEmpty()) return null;
            String caption = "Check the page shows “" + name + "”.";
            for (Target target : found) {
                if (target.kind() != Target.Kind.CSS && target.kind() != Target.Kind.TEST_ID) return new BrowserStep(StepAction.EXPECT_VISIBLE, scrubbed(target), null, caption);
            }
            if (role.equals("heading") || role.equals("button")) return new BrowserStep(StepAction.EXPECT_TEXT, scrubbed(found.getFirst()), whole(name), caption);
            for (Target.Kind kind : List.of(Target.Kind.LABEL, Target.Kind.PLACEHOLDER)) {
                if (browser.count(Target.of(kind, name)) == 1) return new BrowserStep(StepAction.EXPECT_VISIBLE, Target.of(kind, name), null, caption);
            }
            return null;
        }

        /** The one element the page calls that: with several, which one the map means is not known. */
        private Target one(String role, String name) throws BrowserException, NotBuilt {
            List<Target> found = browser.called(role, name);
            if (found.size() > 1) throw new NotBuilt("mapTests.several", name, found.size());
            return first(found, name);
        }

        private Target first(List<Target> found, String name) throws NotBuilt {
            if (found.isEmpty()) throw new NotBuilt("mapTests.notFound", name);
            return scrubbed(found.getFirst());
        }

        private BrowserStep done(StepAction action, Target target, String value, String caption) throws BrowserException {
            BrowserStep step = browser.pressed(new BrowserStep(action, scrubbed(target), value, caption));
            browser.perform(step);
            return step;
        }

        private String key(String url) { return PageKey.of(origin, url, login); }

        /** The steps read again as a file's are: a page's words are data, trusted no more than a model's. */
        private List<PlanStep> stored() throws NotBuilt {
            List<PlanStep> read = new ArrayList<>();
            for (PlanStep step : steps) {
                try {
                    read.add(new PlanStep(StepParser.stored(StepJson.of(step.action()), origin),
                            step.expected() == null ? null : StepParser.stored(StepJson.of(step.expected()), origin)));
                } catch (InvalidStepException refused) {
                    throw new NotBuilt("mapTests.failed", refused.getMessage());
                }
            }
            return read;
        }
    }

    private Target scrubbed(Target target) { return new Target(target.kind(), target.role(), login.scrub(target.text())); }

    /** A text the map cut short, without its mark. */
    private static String whole(String text) { return text.endsWith("…") ? text.substring(0, text.length() - 1) : text; }

    /** {@code role "name"}, as an outline tells a control. */
    private static String fieldOf(Shown shown) {
        return switch (shown) {
            case Control control -> control.role() + " \"" + control.name() + "\"";
            case StillAsks asks -> asks.role() + " \"" + asks.field() + "\"";
            default -> "";
        };
    }

    /** The smallest element in view that shows a value typed, alone or among other words; never the field it is typed in. */
    private static Target textOf(String value) {
        return Target.of(Target.Kind.CSS, Target.SHOWS_TEXT + "\"" + value + "\"):not(textarea):not(option):visible");
    }
}
