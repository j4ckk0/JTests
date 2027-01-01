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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.net.URI;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Build with no language model chosen: what the chat reads itself is done; what needs a model is refused at once, saying so. */
class WithoutAModelTest {

    private static final TestExecutor NO_RUNS = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    @Test
    void doesWhatTheChatReadsItselfAndRefusesWhatNeedsAModelBeforeOpeningTheSite(@TempDir Path folder) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), NO_RUNS, Map::of);
        BuildSessionTest.FakeBrowser browser = new BuildSessionTest.FakeBrowser();
        int[] opened = {0};
        JTests jtests = new JTests(visible -> {
            opened[0]++;
            return browser;
        }, settings -> {
            throw new AssertionError("no model is chosen");
        }, ModelSettingsStore.inMemory(), workbench);
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        workbench.library().save(site.id(), TestPlan.ofActions("OpenOrders", "Open the orders", URI.create("https://app.example/home"), List.of(), false, null,
                List.of(click("Orders", "Open the orders"), click("Cart", "Open the cart"))));
        jtests.chooseTest(site.id(), "OpenOrders");

        JTestsException refused = assertThrows(JTestsException.class, () -> jtests.chat("then open the profile"));
        assertEquals("Choose a language model first: the integrated one, Ollama on this computer, a server, or Claude.", refused.getMessage());
        assertEquals(0, opened[0], "refused before the site is opened");
        assertThrows(JTestsException.class, () -> jtests.chat("change step 2: click the cart instead"));

        BuildState removed = jtests.chat("remove step 3");
        assertEquals(List.of("Open the orders"), removed.steps().stream().map(step -> step.action().caption()).toList(), "read by the chat itself");
        assertEquals(List.of("Open the orders", "Open the cart"), jtests.chat("undo").steps().stream().map(step -> step.action().caption()).toList());

        jtests.chat("the orders step should press Reserve instead");
        BuildState unread = ChatAndLibraryTest.awaitEnd(jtests);
        assertEquals("Choose a language model first: the integrated one, Ollama on this computer, a server, or Claude.", unread.chat().getLast().text(),
                "a change the chat cannot read itself: no model to read it, said so");
        assertFalse(unread.working());

        jtests.chat("where is the export", ChatMode.ASK);
        BuildState asked = ChatAndLibraryTest.awaitEnd(jtests);
        assertFalse(asked.chat().getLast().text().startsWith("Choose a language model first"), asked.chat().getLast().text());
        assertEquals(0, opened[0], "a question with no model: the guide's sections named, the site not opened");
    }

    private static BrowserStep click(String text, String caption) {
        return new BrowserStep(StepAction.CLICK, Target.of(Target.Kind.TEXT, text), null, caption);
    }
}
