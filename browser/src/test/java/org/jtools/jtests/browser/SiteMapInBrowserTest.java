package org.jtools.jtests.browser;


/*-
 * #%L
 * JTests browser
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
 * opened for the link it draws, the routes of a page, its forms; the page behind a button left out; nothing changed on
 * the site.
 */
class SiteMapInBrowserTest {

    @Test
    void mapsTheShopWithoutChangingAnythingOnIt() throws Exception {
        try (FixtureApplication shop = new FixtureApplication();
             Browser browser = PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            SiteMapper.Outcome outcome = SiteMapper.map(browser, shop.url("/home"), new Credentials(FixtureApplication.USERNAME, FixtureApplication.PASSWORD),
                    Clock.systemUTC(), new SiteMapper.Progress() {
                        @Override
                        public void at(String key, int pagesFound) {}

                        @Override
                        public boolean stopAsked() { return false; }
                    });
            SiteMap map = outcome.map();

            assertEquals(List.of("/home", "/orders", "/help", "/profile", "/settings", "/help#/faq", "/help#/hours", "/reports"), map.keys(), outcome.note());
            assertTrue(map.page("/home").orElseThrow().links().contains(new SiteMap.Link("Settings", "/settings")), "the script's link, clicked");
            assertTrue(map.page("/help").orElseThrow().links().contains(new SiteMap.Link("Reports", "/reports")), "the menu's link, once it is opened");
            assertEquals(List.of("Help", "Questions"), map.page("/help#/faq").orElseThrow().headings(), "a route of the page, as it shows it");
            assertEquals(List.of("Orders"), map.page("/orders").orElseThrow().headings());
            assertEquals(List.of(new SiteMap.Form("", List.of("textbox \"Product\""), "button \"Save\"")), map.page("/orders").orElseThrow().forms(),
                    "the form a script draws");
            assertEquals(List.of("button \"Save\""), map.page("/settings").orElseThrow().controls(), "a form without a field is a button");

            List<String> asked = shop.requests;
            assertFalse(asked.contains("GET /logout"), "never the way out: " + asked);
            assertFalse(asked.contains("GET /contact"), "never a button that is no menu: " + asked);
            assertEquals(List.of("POST /login"), asked.stream().filter(request -> request.startsWith("POST")).toList(), "no form sent but the login: " + asked);
            String written = SiteMapMarkdown.write(map);
            assertFalse(written.contains(FixtureApplication.USERNAME) || written.contains(FixtureApplication.PASSWORD), written);
        }
    }
}
