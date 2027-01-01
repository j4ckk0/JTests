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

import java.util.ArrayList;
import java.util.List;

/**
 * The words tests use most, in English and in French: a sentence in one language names the page's elements, and the
 * test's steps, in the other. Read by the elements put first for the model (ElementMatches) and by Build's checks of
 * the words a sentence shares with a step or an element (StepWords).
 */
public final class SameWords {

    /**
     * Groups written without accents, a word of one standing for the others: "supprime l'étape du paiement" finds the
     * step "Pay". A stem of five letters or more stands for the words it begins, a shorter one for itself only: "nom"
     * is not "nombre".
     */
    private static final List<List<String>> GROUPS = List.of(
            List.of("pay", "paid", "paying", "payment", "paiement", "payer", "paye", "regle", "reglement"),
            List.of("cart", "basket", "panier"),
            List.of("ticket", "tickets", "billet", "billets"),
            List.of("seat", "seats", "places", "siege", "sieges"),
            List.of("search", "recherch", "cherche", "chercher"),
            List.of("name", "nom"),
            List.of("receipt", "recu", "facture", "invoice"),
            List.of("room", "rooms", "chambre"),
            List.of("night", "nights", "nuit", "nuits"),
            List.of("arrival", "arrive", "arrivee"),
            List.of("login", "log", "connexion", "connecter", "connecte"),
            List.of("logout", "deconnexion", "deconnecter", "deconnecte"),
            List.of("order", "orders", "commande", "commander"),
            List.of("book", "books", "livre", "livres"),
            List.of("borrow", "emprunt"),
            List.of("booking", "bookings", "reserv"),
            List.of("loan", "loans", "pret", "prets"),
            List.of("save", "saved", "enregistr", "sauvegard"),
            List.of("confirm", "confirmation"),
            List.of("download", "telecharg"),
            List.of("open", "opens", "opening", "opened", "ouvre", "ouvrir", "ouvert", "ouverte", "ouverture"),
            List.of("product", "produit"),
            List.of("item", "items", "article", "articles"),
            List.of("price", "prix", "tarif"),
            List.of("home", "accueil"),
            List.of("account", "compte"),
            List.of("summary", "recap", "recapitulatif", "overview"),
            List.of("transfer", "transfers", "virement", "virements"),
            List.of("payee", "payees", "beneficiaire", "beneficiaires"),
            List.of("balance", "solde"),
            List.of("profile", "profil"),
            List.of("password", "motdepasse"),
            List.of("user", "username", "utilisateur"),
            List.of("inventory", "inventaire", "stock"),
            List.of("checkout", "caisse"),
            List.of("bag", "backpack", "sac"),
            List.of("total", "montant", "amount", "somme"),
            List.of("delivery", "shipping", "livraison"),
            List.of("address", "adresse"),
            List.of("email", "mail", "courriel"),
            List.of("report", "rapport"),
            List.of("send", "sent", "envoi", "envoy", "submit", "submitted", "soumet", "soumettre", "soumission"),
            List.of("title", "titre"),
            List.of("template", "modele"),
            List.of("category", "categories", "categorie"),
            List.of("create", "created", "creat", "creation", "cree", "creer"),
            List.of("station", "stations", "gare", "gares"),
            List.of("choose", "chose", "chosen", "choice", "pick", "picked", "select", "choisi", "choix"),
            List.of("tick", "ticked", "ticking", "coche", "cocher", "coches"),
            List.of("clear", "cleared", "clearing", "empty", "emptied", "vide", "vider", "videz", "vidage"));

    private SameWords() {}

    /** The words that stand for that one — a word written in lower case, without its accents —, itself left out. */
    public static List<String> others(String word) {
        List<String> others = new ArrayList<>();
        for (List<String> group : GROUPS) {
            if (group.stream().anyMatch(stem -> stem.length() >= 5 ? word.startsWith(stem) : word.equals(stem))) {
                group.stream().filter(other -> !other.equals(word) && !others.contains(other)).forEach(others::add);
            }
        }
        return others;
    }
}
