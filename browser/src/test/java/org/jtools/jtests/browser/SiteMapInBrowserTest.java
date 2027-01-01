package org.jtools.jtests.browser;


/*-
 * #%L
 * JTests browser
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.util.List;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.sitemap.SiteMap;
import org.jtools.jtests.core.sitemap.SiteMapMarkdown;
import org.jtools.jtests.core.sitemap.SiteMapper;
import org.junit.jupiter.api.Test;

/**
 * The site map of the fixture shop, in Chromium: its pages found by their links, a script's link clicked, a menu
 * opened for the link it draws, the routes of a page, its forms; a form's buttons pressed, four levels deep, for the
 * sub-form and the page they show, the one that sends it never, the write another sends stopped in the browser; the
 * page behind a button outside a form left out; nothing changed on the site.
 */
class SiteMapInBrowserTest {

    @Test
    void mapsTheShopWithoutChangingAnythingOnIt() throws Exception {
        try (FixtureApplication shop = new FixtureApplication();
             Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            long started = System.nanoTime();
            SiteMapper.Outcome outcome = SiteMapper.map(browser, shop.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD),
                    Clock.systemUTC(), new SiteMapper.Progress() {
                        @Override
                        public void at(String key, int pagesFound) {}

                        @Override
                        public boolean stopAsked() { return false; }

                        @Override
                        public boolean leaveAlone(int seconds) { return false; }
                    });
            SiteMap map = outcome.map();
            System.out.println("The fixture shop mapped in " + (System.nanoTime() - started) / 1_000_000 + " ms, " + map.keys().size() + " pages");

            assertEquals(List.of("/home", "/orders", "/help", "/profile", "/help#/faq", "/help#/hours", "/settings", "/reports", "/reports/new",
                    "/reports/templates", "/contact"), map.keys(), outcome.note());
            assertTrue(map.page("/home").orElseThrow().links().contains(new SiteMap.Link("Settings", "/settings")), "the script's link, clicked");
            assertTrue(map.page("/help").orElseThrow().links().contains(new SiteMap.Link("Reports", "/reports")), "the menu's link, once it is opened");
            assertEquals(List.of("Help", "Questions"), map.page("/help#/faq").orElseThrow().headings(), "a route of the page, as it shows it");
            assertEquals(List.of("Orders"), map.page("/orders").orElseThrow().headings());
            assertEquals(List.of(new SiteMap.Form("", List.of("textbox \"Product\""), "button \"Save\"")), map.page("/orders").orElseThrow().forms(),
                    "the form a script draws");
            assertEquals(List.of("button \"Save\""), map.page("/settings").orElseThrow().controls(), "a form without a field is a button");

            SiteMap.Page report = map.page("/reports/new").orElseThrow();
            assertEquals(List.of(
                    new SiteMap.Form("Report", List.of("textbox \"Title\" (required)", "combobox \"Period\" (required)"), "button \"Publish\"", "",
                            List.of("button \"Preview\" → POST /reports/preview")),
                    new SiteMap.Form("Draft", List.of("textbox \"Note\""), "button \"Continue\"", "", List.of("button \"Continue\" → POST /reports/drafts")),
                    new SiteMap.Form("Section", List.of("textbox \"Heading\" (required)"), "button \"Save the section\"", "button \"Add a section\"",
                            List.of())),
                    report.forms(), "the page's forms, then the sub-form four levels deep — the chart's, a fifth, not —; the preview and the draft stopped");
            assertTrue(report.links().contains(new SiteMap.Link("Choose a template", "/reports/templates", "button")), "the page a form's button leads to");
            assertEquals(List.of("Templates"), map.page("/reports/templates").orElseThrow().headings());
            assertEquals(report, SiteMapMarkdown.read(SiteMapMarkdown.write(map)).page("/reports/new").orElseThrow(), "the map's file says it all");

            List<String> asked = shop.requests;
            assertFalse(asked.contains("POST /reports/preview"), "the write a button named like none sends, stopped: " + asked);
            assertFalse(asked.contains("POST /reports/drafts"), "a form sent by a button named like none, stopped: " + asked);
            assertFalse(asked.contains("GET /logout"), "never the way out: " + asked);
            assertFalse(asked.contains("POST /contact"), "the form of a page a button leads to, never sent: " + asked);
            assertTrue(map.page("/help#/faq").orElseThrow().links().contains(new SiteMap.Link("Contact us", "/contact", "button")),
                    "a button that leads to a page, on a page linked to hardly any other");
            assertEquals(List.of("POST /login"), asked.stream().filter(request -> request.startsWith("POST")).toList(), "no form sent but the login: " + asked);
            String written = SiteMapMarkdown.write(map);
            assertFalse(written.contains(FixtureApplication.USERNAME) || written.contains(FixtureApplication.PASSWORD), written);
        }
    }
}
