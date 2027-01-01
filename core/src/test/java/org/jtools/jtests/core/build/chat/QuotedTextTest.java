package org.jtools.jtests.core.build.chat;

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

import static org.jtools.jtests.core.build.chat.StepWordsTest.shop;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Locale;

import org.junit.jupiter.api.Test;

class QuotedTextTest {

    @Test
    void doubtsAQuotedTextTheReadingTranslates() throws Exception {
        assertEquals("Your sentence quotes “Réservation confirmée”, which my reading does not keep: if that is not what you meant, say “no”, then say it again with the text in quotes.",
                QuotedText.lost("après le paiement on doit voir \"Réservation confirmée\"", new ChatCommand.Expect(7, "Booking confirmed."), shop()).english());
        assertEquals("Votre phrase cite « J'accepte les conditions », que ma lecture ne garde pas : si ce n’est pas ce que vous vouliez dire, dites « non », puis redites-le avec le texte entre guillemets.",
                QuotedText.lost("ajoute avant le paiement une étape qui coche « J'accepte les conditions »", new ChatCommand.Insert(7, true, "accept the terms and conditions"), shop()).in(Locale.FRENCH));
        assertEquals("Your sentence quotes “Réserver la chambre”, which my reading does not keep: if that is not what you meant, say “no”, then say it again with the text in quotes.",
                QuotedText.lost("appelle l'étape du paiement 'Réserver la chambre'", new ChatCommand.Rename(7, "Book the room."), shop()).english());
    }

    @Test
    void trustsAQuotedTextKeptOrThatNamesAStep() throws Exception {
        assertTrue(QuotedText.lost("ajoute avant le paiement une étape qui coche « J’accepte les conditions »",
                new ChatCommand.Insert(7, true, "cocher « J'accepte les conditions »"), shop()).isEmpty(), "kept, apostrophes and case aside");
        assertTrue(QuotedText.lost("the step that clicks \"Checkout\" should click \"Pay now\"", new ChatCommand.Change(6, "click the button \"Pay now\""), shop()).isEmpty(),
                "Checkout names a step");
        assertTrue(QuotedText.lost("rename step 4 to \"View cart\"", new ChatCommand.Rename(4, "View cart"), shop()).isEmpty());
        assertTrue(QuotedText.lost("move \"Open the cart\" to the end", new ChatCommand.MoveToEdge(List.of(4), false), shop()).isEmpty(), "an edit that carries no text");
        assertTrue(QuotedText.lost("change \"Pay\": click \"Pay now\"", new ChatCommand.Change(7, "click Pay now"), shop()).isEmpty(),
                "before the colon a quote names the step; after it, a text kept without its quotes");
        assertTrue(QuotedText.lost("l'étape 3 ne doit plus vérifier qu'il n'y a pas d'erreur", new ChatCommand.DropCheck(List.of(3)), shop()).isEmpty(), "apostrophes, no quotes");
    }

    @Test
    void keepsTheNameTheSentenceQuotesWhenTheModelTranslatesIt() throws Exception {
        assertEquals(new ChatCommand.Rename(4, "Fermer la session"),
                QuotedText.kept("l'étape 4 s'appellera « Fermer la session »", new ChatCommand.Rename(4, "Close the session"), shop()));
        ChatCommand two = new ChatCommand.Rename(4, "Close");
        assertEquals(two, QuotedText.kept("appelle l'étape 4 « Fermer » ou « Quitter »", two, shop()), "two texts quoted: which is unknown");
        ChatCommand notNamed = new ChatCommand.Rename(4, "Remember me");
        assertEquals(notNamed, QuotedText.kept("l'étape 4 doit cocher « Se souvenir de moi »", notNamed, shop()), "no name spoken of: left to the doubts");
        ChatCommand check = new ChatCommand.Expect(4, "Booking confirmed");
        assertEquals(check, QuotedText.kept("l'étape 4 s'appellera « Réservation confirmée »", check, shop()), "only a rename");
    }
}
