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


import java.util.Set;
import java.util.logging.Logger;

import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.sitemap.SiteMaps;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * What Build's steps show of the site, added to its map: the page a step reaches, read there when the map does not
 * know it, and the button or field that led to it — the pages behind a button or a form, which the analysis never
 * reaches. Learning never fails a step and adds no wait to one that stays on its page. A session logged in by hand
 * teaches nothing: JTests does not know that login, so cannot scrub it from what the pages show.
 */
final class MapLearner {

    private static final Logger LOG = Logger.getLogger(MapLearner.class.getName());
    /** The steps that lead somewhere by an element: the element is how the map says the way. */
    private static final Set<StepAction> BY_AN_ELEMENT = Set.of(StepAction.CLICK, StepAction.PRESS, StepAction.SELECT, StepAction.TICK,
            StepAction.UNTICK);
    /** How a step finds its element when it says what a person sees: a test id or a CSS selector does not. */
    private static final Set<Target.Kind> SAID = Set.of(Target.Kind.ROLE, Target.Kind.LABEL, Target.Kind.TEXT, Target.Kind.PLACEHOLDER);

    private final SiteConnection site;
    private volatile BuildMaps maps = BuildMaps.NONE;

    MapLearner(SiteConnection site) {
        this.site = site;
    }

    void use(BuildMaps given) { maps = given; }

    BuildMaps maps() { return maps; }

    /** Where the browser is now — the page a step starts from —; null when it cannot say. */
    String address(Browser browser) {
        try {
            return browser.address();
        } catch (BrowserException | RuntimeException unknown) {
            return null;
        }
    }

    /** The step done from the page at {@code from}: where it led, added to the site's map. */
    void after(String siteId, Browser browser, String from, BrowserStep step) {
        if (from == null || site.loginByHand()) return;
        BuildMaps known = maps;
        try {
            String to = browser.address();
            if (to == null || to.equals(from)) return;
            Browser.PageOutline outline = known.knows(siteId, site.scrub(to)) ? null : browser.outline();
            // a blank page — an address the site does not have, shown as nothing — is no page of the site
            if (outline != null && outline.headings().isEmpty() && outline.controls().isEmpty() && outline.links().isEmpty()
                    && outline.forms().isEmpty() && outline.openers().isEmpty()) return;
            String by = BY_AN_ELEMENT.contains(step.action()) && step.target() != null && SAID.contains(step.target().kind())
                    ? step.target().describe() : "";
            known.learn(siteId, site.credentials(), new SiteMaps.Stepped(from, outline == null ? to : outline.url(), by, outline));
        } catch (BrowserException | RuntimeException notLearned) {
            LOG.fine(() -> "the site map learnt nothing of a step: " + site.scrub(String.valueOf(notLearned.getMessage())));
        }
    }
}
