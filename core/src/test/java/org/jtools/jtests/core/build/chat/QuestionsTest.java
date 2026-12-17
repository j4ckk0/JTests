package org.jtools.jtests.core.build.chat;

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

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

class QuestionsTest {

    @Test
    void readsAQuestionAboutTheSiteOrJTestsInEnglishAndFrench() {
        for (String question : List.of("is there a search box on the home page?", "what's on the basket page?", "which links does the menu have?",
                "how do I export my tests?", "what is Demo for", "ok so where is the logout button?", "tell me about the account page",
                "can I export a test as a Playwright spec?", "y a-t-il un champ de recherche ?", "à quoi sert la démo ?",
                "le site a-t-il un champ pour un code promo ?", "la page est-elle en anglais ?", "bonjour, comment exporter mes tests ?",
                "est-ce qu'il y a des messages d'erreur sur cette page ?", "décris la page d'accueil")) {
            assertTrue(Questions.isQuestion(question), question);
            assertFalse(Questions.isOrder(question), question);
        }
    }

    @Test
    void readsARequestOrAnOrderAsNoQuestionHoweverPolite() {
        for (String order : List.of("can you click the basket?", "could you check that the total is 42 €?", "would you add the backpack?",
                "please open the orders", "click the basket", "check that the total is 42 €", "peux-tu cliquer sur le panier ?",
                "pourriez-vous vérifier le total ?", "est-ce que tu peux chercher du thé ?", "clique sur le panier", "ajoute le sac au panier")) {
            assertFalse(Questions.isQuestion(order), order);
            assertTrue(Questions.isOrder(order), order);
        }
        assertFalse(Questions.isQuestion("add the backpack?"), "an order said with a doubt");
        assertFalse(Questions.isQuestion("do step 4 again"), "\"do\" as an order, no question mark");
        assertFalse(Questions.isOrder("the basket page"), "neither: Ask a question takes it as a question");
    }
}
