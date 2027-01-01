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
import java.util.Map;

import org.jtools.jtests.core.plan.PlanStep;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.FieldLimits;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.sitemap.PageKey;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * The variants of a test that go another way to the same step, as people do: a page a link leads to opened by its
 * address — a bookmark, a link sent by mail —, and a form sent with the Enter key in its last field rather than its
 * button. Each the base's plan with that one step changed, found from how the base's play went: the site should take
 * each as the test.
 */
public final class RouteVariants {

    /** The kind of a page opened by its address rather than its link. */
    public static final String DIRECT_ADDRESS = "direct_address";
    /** The kind of a form sent with the Enter key rather than its button. */
    public static final String KEYBOARD = "keyboard";

    private RouteVariants() {}

    /**
     * The route variants of {@code base}, from how its play went: the fields its steps typed in ({@code limits}, by
     * step number) and the page after each step ({@code reactions}, by its number; after the opening and the login, by
     * the number before the first step's).
     */
    public static List<Variant> of(TestPlan base, Map<Integer, FieldLimits> limits, Map<Integer, PageReaction> reactions) {
        List<Variant> variants = new ArrayList<>();
        for (int index = 0; index < base.steps().size(); index++) {
            int number = base.stepNumber(index);
            BrowserStep action = base.steps().get(index).action();
            PageReaction before = reactions.get(number - 1), after = reactions.get(number);
            if (action.action() != StepAction.CLICK || action.target() == null || before == null || after == null) continue;
            if (followsALink(action) && ledToAnotherPage(base.origin(), before, after) && addressable(base.origin(), after.url())) {
                String path = URI.create(after.url()).getRawPath();
                add(variants, base, index, DIRECT_ADDRESS, new BrowserStep(StepAction.NAVIGATE, null, after.url(), action.caption() + " → " + path));
            }
            Target field = lastFieldBefore(base, index, limits, reactions);
            if (pressesAButton(action) && after.status() != 0 && field != null) {
                add(variants, base, index, KEYBOARD, new BrowserStep(StepAction.PRESS, field, "Enter", action.caption() + " → Enter"));
            }
        }
        return variants;
    }

    private static void add(List<Variant> variants, TestPlan base, int index, String kind, BrowserStep changed) {
        int number = base.stepNumber(index);
        String name = LimitVariants.nameOf(base.className(), number, kind, variants);
        List<PlanStep> steps = new ArrayList<>(base.steps());
        steps.set(index, new PlanStep(changed, steps.get(index).expected()));
        TestPlan plan = new TestPlan(name, base.request(), base.url(), base.origin(), base.loginSteps(), base.loginByHand(), base.start(), steps);
        variants.add(new Variant(name, number, Variant.Family.ROUTE, kind, plan));
    }

    private static boolean followsALink(BrowserStep step) {
        return step.target().kind() == Target.Kind.ROLE && "link".equals(step.target().role());
    }

    private static boolean pressesAButton(BrowserStep step) {
        return step.target().kind() == Target.Kind.ROLE && "button".equals(step.target().role());
    }

    /** Whether the link led to another page of the site, served as it should be. */
    private static boolean ledToAnotherPage(URI origin, PageReaction before, PageReaction after) {
        if (after.status() < 200 || after.status() >= 300) return false;
        String from = PageKey.of(origin, before.url()), to = PageKey.of(origin, after.url());
        return to != null && !to.equals(from);
    }

    /**
     * Whether the page can be opened by its address another day: one of the site, neither a numbered page nor one with
     * an id or a query — an order's page, a search's, which a link made for this play —, nor one whose address the
     * login was taken out of.
     */
    static boolean addressable(URI origin, String url) {
        String key = PageKey.of(origin, url);
        return key != null && !key.contains("…") && PageKey.family(key) == null && !BrowserStep.holdsAPlaceholder(url);
    }

    /**
     * The field typed in last before that step, when no page came in between and the Enter key there may send its
     * form — not a text of several lines, where it starts a line —; null when there is none. Whether that form is the
     * button's, the play sees on the page ({@link VariantPlayer}).
     */
    private static Target lastFieldBefore(TestPlan base, int index, Map<Integer, FieldLimits> limits, Map<Integer, PageReaction> reactions) {
        for (int earlier = index - 1; earlier >= 0; earlier--) {
            BrowserStep step = base.steps().get(earlier).action();
            if (step.action() == StepAction.FILL && step.target() != null) {
                FieldLimits field = limits.get(base.stepNumber(earlier));
                return field != null && "textarea".equals(field.type()) ? null : step.target();
            }
            PageReaction after = reactions.get(base.stepNumber(earlier));
            if (after == null || after.status() != 0) return null;
        }
        return null;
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
}
