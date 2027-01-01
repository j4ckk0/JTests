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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.port.LanguageModel;
import org.jtools.jtests.core.port.ModelRequest;
import org.jtools.jtests.core.port.ModelSettings;
import org.jtools.jtests.core.port.ModelSettingsStore;
import org.jtools.jtests.core.port.TestExecutor;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.Workbench;
import org.jtools.jtests.core.workbench.Workspace;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The chat's "Ask a question": a question answered from the page, the map and the guide, nothing changed; an order offered to Build. */
class AskQuestionTest {

    private static final TestExecutor NO_RUNS = new TestExecutor() {
        @Override
        public void compile(Path sources, List<String> classNames, Path classes) {}

        @Override
        public Execution start(Path classes, List<String> classNames, Map<String, String> environment, Listener listener) {
            throw new UnsupportedOperationException("no runs here");
        }
    };

    private static final String MAP = """
            # Site map — https://app.example

            About the site: a shop.

            ## Pages

            ### /home
            - Purpose: the home page, a search box.

            ### /cart.html
            - Purpose: the basket, with a Promo code field.
            """;

    /** A model that makes a step of what it is asked to build, and answers a question with {@code answer}; every request kept. */
    static final class Model implements LanguageModel {
        final List<ModelRequest> asked = new CopyOnWriteArrayList<>();
        volatile String answer = "{\"answer\":\"The basket page has a Promo code field.\",\"source\":\"map\","
                + "\"check\":\"check that the basket page shows a Promo code field\"}";

        @Override
        public String answer(ModelRequest request) {
            asked.add(request);
            if (request.system().startsWith("You answer a person's question")) return answer;
            return "{\"action\":\"click\",\"target\":{\"by\":\"text\",\"text\":\"Orders\"},\"caption\":\"Open the orders\"}";
        }

        @Override
        public String describe() { return "fake"; }

        long questions() { return asked.stream().filter(request -> request.system().startsWith("You answer a person's question")).count(); }
    }

    private record Shop(JTests jtests, Model model, Site site) {}

    private static Shop shop(Path folder, boolean withModel) throws Exception {
        Workbench workbench = new Workbench(new Workspace(folder), NO_RUNS, Map::of);
        Model model = new Model();
        JTests jtests = new JTests(visible -> new BuildSessionTest.FakeBrowser(), settings -> model, ModelSettingsStore.inMemory(), workbench);
        if (withModel) jtests.modelChoice().useModel(new ModelSettings(ModelSettings.Provider.OLLAMA, ModelSettings.OLLAMA_URL, "fake", ""));
        Site site = workbench.sites().save("", "Shop", "https://app.example/home");
        workbench.workspace().writeSiteMap(site.id(), MAP);
        jtests.createTest(site.id(), "OpenOrders");
        return new Shop(jtests, model, site);
    }

    @Test
    void answersAQuestionFromThePageTheMapAndTheGuideChangingNothingAndOffersItsCheck(@TempDir Path folder) throws Exception {
        Shop shop = shop(folder, true);
        shop.jtests().chat("Open the orders");
        ChatAndLibraryTest.awaitEnd(shop.jtests());
        assertEquals(1, shop.jtests().state().steps().size());

        shop.jtests().chat("what is on the basket page?", ChatMode.ASK);
        BuildState answered = ChatAndLibraryTest.awaitEnd(shop.jtests());
        assertEquals(1, answered.steps().size(), "nothing changed");
        ModelRequest request = shop.model().asked.getLast();
        assertTrue(request.question().startsWith("Question: what is on the basket page?"));
        assertTrue(request.question().contains("- link \"Orders\""), "the page open, as its accessibility tree");
        assertTrue(request.question().contains("[/cart.html]"), "the map's page the question names");
        ChatEntry last = answered.chat().getLast();
        assertEquals(ChatEntry.Kind.INFO, last.kind());
        assertEquals("The basket page has a Promo code field. From the site’s map.", last.text());
        assertEquals(new ChatEntry.Offer(ChatMode.BUILD, "check that the basket page shows a Promo code field", false), last.offer());

        shop.model().answer = "{\"answer\":\"File ▸ Export tests… writes them as a zip.\",\"source\":\"guide\",\"check\":\"check the zip\"}";
        shop.jtests().chat("how do I export my tests?", ChatMode.ASK);
        ChatEntry guide = ChatAndLibraryTest.awaitEnd(shop.jtests()).chat().getLast();
        assertTrue(guide.text().startsWith("File ▸ Export tests… writes them as a zip. From the user guide: “"), guide.text());
        assertTrue(guide.text().contains("Export and import"), guide.text());
        assertEquals(null, guide.offer(), "a check only of what the site shows");
        assertTrue(shop.model().asked.getLast().question().contains("Export and import]"), "the guide's passage the question names");
    }

    @Test
    void offersAnOrderSaidInAskAQuestionToBuildAndAQuestionSaidInBuildToAskChangingNothing(@TempDir Path folder) throws Exception {
        Shop shop = shop(folder, true);
        shop.jtests().chat("Open the orders");
        ChatAndLibraryTest.awaitEnd(shop.jtests());
        int asked = shop.model().asked.size();

        BuildState order = shop.jtests().chat("remove step 3", ChatMode.ASK);
        assertEquals(1, order.steps().size(), "not removed");
        assertEquals(new ChatEntry.Offer(ChatMode.BUILD, "remove step 3", true), order.chat().getLast().offer());
        assertEquals(new ChatEntry.Offer(ChatMode.BUILD, "click the basket", true),
                shop.jtests().chat("click the basket", ChatMode.ASK).chat().getLast().offer());

        BuildState question = shop.jtests().chat("is there a search box on the home page?");
        assertFalse(question.working(), "no step looked for");
        assertEquals(1, question.steps().size());
        assertEquals(new ChatEntry.Offer(ChatMode.ASK, "is there a search box on the home page?", true), question.chat().getLast().offer());
        assertEquals(asked, shop.model().asked.size(), "the model asked nothing");

        // a question about the steps is answered in either mode
        assertTrue(shop.jtests().chat("what are the steps?", ChatMode.ASK).chat().getLast().text().contains("Open the orders"));
    }

    @Test
    void namesTheGuidesSectionsWithoutAModel(@TempDir Path folder) throws Exception {
        Shop shop = shop(folder, false);
        shop.jtests().chat("how do I export my tests?", ChatMode.ASK);
        ChatEntry answer = ChatAndLibraryTest.awaitEnd(shop.jtests()).chat().getLast();
        assertTrue(answer.text().startsWith("No language model is chosen, so I cannot answer: the user guide speaks of it in “"), answer.text());
        assertTrue(answer.text().contains("Export and import"), answer.text());
        assertEquals(0, shop.model().questions());
    }
}
