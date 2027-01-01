package org.jtools.jtests.core.prompt;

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
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class PassagesTest {

    private static final String GUIDE = """
            # JTests — user guide

            ## The workspace

            Your tests are kept in the workspace folder.

            ### Export and import

            - **Export tests…** writes a zip of the tests,
              each as a JUnit class.
            - **Import tests…** reads one back.

            | Format | What |
            |---|---|
            | Playwright Test project | each test as a spec |

            ## Choosing a language model

            Ollama, a server, or Claude.
            """;

    @Test
    void cutsMarkdownAtItsHeadingsParagraphsItemsAndRowsUnderTheirSections() {
        List<Passages.Passage> passages = Passages.ofMarkdown(GUIDE);
        assertEquals(List.of(
                new Passages.Passage("The workspace", "Your tests are kept in the workspace folder."),
                new Passages.Passage("The workspace › Export and import", "- **Export tests…** writes a zip of the tests, each as a JUnit class."),
                new Passages.Passage("The workspace › Export and import", "- **Import tests…** reads one back."),
                new Passages.Passage("The workspace › Export and import", "| Format | What |"),
                new Passages.Passage("The workspace › Export and import", "| Playwright Test project | each test as a spec |"),
                new Passages.Passage("Choosing a language model", "Ollama, a server, or Claude.")), passages);
    }

    @Test
    void choosesThePassagesAQuestionsWordsNameInEitherLanguageWithinItsRoom() {
        List<Passages.Passage> passages = Passages.ofMarkdown(GUIDE);
        assertEquals("The workspace › Export and import", Passages.chosen("how do I export my tests?", passages, 0, 2_000).getFirst().heading());
        assertEquals("The workspace › Export and import", Passages.chosen("comment exporter mes tests ?", passages, 0, 2_000).getFirst().heading(),
                "\"exporter\" is \"export\"");
        assertEquals("Choosing a language model", Passages.chosen("quels modèles de langage ?", passages, 0, 2_000).getFirst().heading(),
                "\"langage\" is \"language\"");
        assertEquals(List.of(), Passages.chosen("what's the weather like?", passages, 0, 2_000), "nothing named");
        assertEquals(1, Passages.chosen("how do I export my tests?", passages, 0, 120).size(), "as many as fit");
    }

    @Test
    void cutsASiteMapIntoItsPagesWhatTheSiteIsFirst() {
        String map = """
                # Site map — https://shop.example

                Analysed by JTests on 2026-12-16 07:08.
                Purposes and other names written by: Ollama qwen3:1.7b
                About the site: a shop.

                ## Pages

                ### /
                - Purpose: the home page, a search box.

                ### /cart.html
                - Purpose: the basket, a Promo code field.
                """;
        List<Passages.Passage> pages = Passages.ofSiteMap(map);
        assertEquals(List.of("", "/", "/cart.html"), pages.stream().map(Passages.Passage::heading).toList());
        List<Passages.Passage> chosen = Passages.chosen("what's on the basket page?", pages, 1, 2_000);
        assertEquals("About the site: a shop.", chosen.getFirst().text(), "what the site is, whatever is asked; never how the map was made");
        assertEquals("/cart.html", chosen.get(1).heading());
    }
}
