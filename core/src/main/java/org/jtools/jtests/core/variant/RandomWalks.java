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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.sitemap.RiskyNames;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.variant.VariantPlayer.Base;

/**
 * The random walks, the third family of variants: where they start in the test, what they may click on a page and what
 * never — a way out of the session, what deletes or undoes —, and the variant a walk makes of the steps it took.
 * {@link VariantPlayer#wander} plays them.
 */
final class RandomWalks {

    private RandomWalks() {}

    /** The kind of a random walk's variant. */
    static final String RANDOM = "random";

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
     * out of the session ({@link RiskyNames#risky}): what destroys, empties, undoes or ends something. A button wrongly
     * left costs the walk nothing.
     */
    static final Pattern DESTROYS = Pattern.compile("(?iuU)(^|\\W)(delete|remove|reset|clear|empty|erase|destroy|purge|wipe|cancel|"
            + "unsubscribe|deactivate|disable|revoke|terminate|close\\s+(my\\s+|the\\s+|your\\s+)?account|discard|drop|"
            + "supprimer|effacer|vider|annuler|r[ée]silier|d[ée]sactiver|r[ée]voquer|d[ée]sabonner|fermer\\s+(mon\\s+|le\\s+|votre\\s+)?compte|"
            + "retirer|enlever|r[ée]initialiser|d[ée]truire|purger)(\\W|$)");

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
     * What a walk may click on that page: its links to the site's pages, its buttons and tabs — none that leaves the
     * session or deletes, nor one whose name shows the site's login.
     */
    static List<BrowserStep> choices(Browser.PageOutline outline, URI origin, Credentials login) {
        List<BrowserStep> choices = new ArrayList<>();
        for (Browser.OutlineLink link : outline.links()) {
            String name = link.name().strip();
            if (!link.visible() || name.isEmpty() || PageKey.of(origin, link.address()) == null || never(name, link.href()) || showsTheLogin(name, login)) continue;
            choices.add(new BrowserStep(StepAction.CLICK, Target.role("link", name), null, "Click “" + name + "”"));
        }
        for (String control : outline.controls()) {
            Matcher read = CONTROL.matcher(control);
            if (!read.matches() || never(read.group(2), "") || showsTheLogin(read.group(2), login)) continue;
            choices.add(new BrowserStep(StepAction.CLICK, Target.role(read.group(1), read.group(2)), null, "Click “" + read.group(2) + "”"));
        }
        return choices.stream().distinct().toList();
    }

    /** Whether that name shows the site's login — "Signed in as alice" —, which a walk's steps would carry to the page and a test. */
    private static boolean showsTheLogin(String name, Credentials login) {
        return !login.scrub(name).equals(name);
    }

    /** Whether a walk never clicks that link or button. */
    private static boolean never(String name, String href) {
        return RiskyNames.risky(name, href) || DESTROYS.matcher(name).find() || DESTROYS.matcher(href == null ? "" : href).find();
    }

    /** The variant a walk makes of the steps it took, from the test's first: named by where it starts. */
    static Variant walk(TestPlan plan, String name, int first, List<PlanStep> steps) {
        return new Variant(name, first, Variant.Family.RANDOM, RANDOM,
                new TestPlan(name, plan.request(), plan.url(), plan.origin(), plan.loginSteps(), plan.loginByHand(), plan.start(), steps));
    }
}
