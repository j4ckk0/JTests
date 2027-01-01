package org.jtools.jtests.runner;

/*-
 * #%L
 * JTests runner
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

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.browser.FixtureApplication;
import org.jtools.jtests.browser.PlaywrightBrowser;
import org.jtools.jtests.browser.PlaywrightInstallation;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.build.BuildState;
import org.jtools.jtests.core.build.ChatEntry;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where a navigation landed, in a real browser on the fixture shop, which answers an address it does not have with
 * its home page: the chat says so of /contact-us and /menu — and of #/hours, which the site's root shows as its home —,
 * and nothing of the shop's own pages: those drawn late, those reached by a script, the site's root, the help page's
 * route.
 */
class BuildLandingTest {

    private static final String DONE = "{\"action\":\"done\",\"summary\":\"nothing more\"}";

    @Test
    void saysWhenAnAddressShowsTheHomePageAndOnlyThen(@TempDir Path folder) throws Exception {
        ChatToRunTest.ScriptedModel model = new ChatToRunTest.ScriptedModel();
        try (FixtureApplication application = new FixtureApplication()) {
            Workbench workbench = new Workbench(new Workspace(folder), new JUnitTestExecutor(), Map::of);
            JTests jtests = new JTests(PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true), settings -> model,
                    ModelSettingsStore.inMemory(), workbench);
            try {
                jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "scripted", ""));
                Site site = workbench.sites().save("", "Fixture", application.url("/home").toString());
                workbench.sites().setLogin(site.id(), FixtureApplication.USERNAME, FixtureApplication.PASSWORD);
                jtests.createTest(site.id(), "Landing");
                said(jtests, model, "open the help", "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Help\"},\"caption\":\"Open the help\"}");

                // a route alone is read from the site's root, not the page it was said on: the root's route shows the home
                for (String madeUp : List.of("/contact-us", "/menu", "#/hours")) {
                    String address = madeUp.startsWith("#") ? madeUp : application.url(madeUp).toString();
                    String shown = madeUp.startsWith("#") ? "/" + madeUp : madeUp;
                    List<String> lines = said(jtests, model, "go there", navigate(address));
                    assertEquals(1, lines.stream().filter(line -> line.contains("goes to " + shown + ", which shows the same page as /home")).count(),
                            madeUp + ": " + lines);
                }
                for (String own : List.of("/orders", "/settings", "/reports", "/", "/help", "/help#/hours")) {
                    List<String> lines = said(jtests, model, "go there", navigate(application.url(own).toString()));
                    assertFalse(lines.stream().anyMatch(line -> line.contains(", which shows ")), own + ": " + lines);
                }
            } finally {
                jtests.close();
            }
        }
    }

    private static String navigate(String address) {
        return "{\"action\":\"navigate\",\"value\":\"" + address + "\",\"caption\":\"Go there\"}";
    }

    /** What the chat said of that message, its step answered so; its expected result is "done", refused, and the step kept without one. */
    private static List<String> said(JTests jtests, ChatToRunTest.ScriptedModel model, String message, String step) throws InterruptedException {
        int before = jtests.state().chat().size();
        int steps = jtests.state().steps().size();
        model.answers.add(step);
        model.answers.add(DONE);
        jtests.chat(message);
        for (int i = 0; i < 600 && jtests.state().working(); i++) Thread.sleep(100);
        BuildState state = jtests.state();
        List<String> lines = state.chat().subList(before, state.chat().size()).stream().map(ChatEntry::text).toList();
        assertFalse(state.working(), "still working: " + lines);
        assertEquals(steps + 1, state.steps().size(), "the step is kept: " + lines);
        return lines;
    }
}
