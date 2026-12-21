package org.jtools.jtests.api;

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

import static org.jtools.jtests.api.ApiBodies.text;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.logging.Logger;
import java.util.stream.Collectors;

import org.jtools.framework.server.Answer;
import org.jtools.framework.server.Exchange;
import org.jtools.framework.server.WebServer;
import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTests;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.document.DocumentTests;
import org.jtools.jtests.core.document.DocumentText;
import org.jtools.jtests.core.document.Documents;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestSuite;

/**
 * The routes of the suites proposed from documents: a document read — its text, as the page read its file —, the
 * reading followed and stopped, the tests proposed chosen, one built in Build, a document forgotten; whether a
 * document must be let go to a model not on this computer first. Each answers the site's documents, its sentences in the
 * page's language.
 */
final class DocumentsApi {
    private static final Logger LOG = Logger.getLogger(DocumentsApi.class.getName());

    static final String DOCUMENTS = WebServer.API + "/documents";
    /** {@code ?site=…&file=…}, the file as it is for body: the document read — a PDF, a Word file are no text. */
    static final String READ = WebServer.API + "/documents/read";
    static final String STOP = WebServer.API + "/documents/stop";
    /** {@code {"site", "allowed"}}: whether documents may be sent to a model not on this computer. */
    static final String ALLOW_REMOTE = WebServer.API + "/documents/allow-remote";
    /** {@code {"site", "document", "chosen": [places]}}: the proposals to build. */
    static final String CHOOSE = WebServer.API + "/documents/choose";
    /** {@code {"site", "document", "proposal": place}}: a new test in Build, its request offered in the message box. */
    static final String BUILD = WebServer.API + "/documents/build";
    /** {@code {"site", "document"}}: what was proposed from it forgotten; its tests and its suite stay. */
    static final String DELETE = WebServer.API + "/documents/delete";

    private DocumentsApi() {}

    static void endpoints(WebServer server, JTests application) {
        Documents documents = application.documents();
        server.get(DOCUMENTS, answer(ex -> ex.query("site", ""), application))
                .post(READ, answer(ex -> {
                    String site = ex.query("site", "");
                    // read no further than the largest file JTests reads: the request says nothing it must be believed on
                    byte[] file = ex.getRequestBody().readNBytes(DocumentText.MOST_BYTES + 1);
                    application.readDocument(site, ex.query("file", ""), file);
                    return site;
                }, application))
                .post(STOP, answer(ex -> {
                    String site = text(ex.jsonObject(), "site");
                    documents.stop(site);
                    return site;
                }, application))
                .post(ALLOW_REMOTE, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    application.letDocumentsSend(Boolean.TRUE.equals(body.get("allowed")));
                    return text(body, "site");
                }, application))
                .post(CHOOSE, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    List<Integer> chosen = body.get("chosen") instanceof List<?> list
                            ? list.stream().filter(Number.class::isInstance).map(number -> ((Number) number).intValue()).toList() : List.of();
                    documents.choose(text(body, "site"), text(body, "document"), chosen);
                    return text(body, "site");
                }, application))
                .post(BUILD, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    int proposal = body.get("proposal") instanceof Number number ? number.intValue() : -1;
                    application.buildProposal(text(body, "site"), text(body, "document"), proposal);
                    return text(body, "site");
                }, application))
                .post(DELETE, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    documents.delete(text(body, "site"), text(body, "document"));
                    return text(body, "site");
                }, application));
    }

    /** What a call on a site's documents does: the site whose documents are answered after it. */
    @FunctionalInterface
    private interface DocumentsCall {
        String call(Exchange ex) throws Exception;
    }

    /** The endpoint of a call: the site's documents after it; a refusal of JTests' a 409 {@code {"error"}}, in the page's language. */
    private static WebServer.Endpoint answer(DocumentsCall call, JTests application) {
        return ex -> {
            try {
                return documents(application, application.workbench().sites().require(call.call(ex)), ex.language());
            } catch (JTestsException refused) {
                LOG.info(() -> ex.getRequestMethod() + " " + ex.getRequestURI().getPath() + " refused: " + refused.getMessage());
                Map<String, Object> out = Json.obj();
                out.put("error", refused.said().in(ex.language()));
                return Answer.json(409, out);
            }
        };
    }

    /**
     * A site's documents: whether one would go to a model not on this computer the user has not let it go to, whether
     * the site was analysed — its map is what the model names the site's pages and buttons from —, the reading
     * under way or the last — the document, how many parts of how many, why it stopped short —, and what was proposed
     * from each document — its file, how many parts were left unread, whether its suite is made, and each test
     * proposed: its request, the part it comes from, whether it is chosen, its test's name, and whether that test is built.
     */
    static Map<String, Object> documents(JTests application, Site site, Locale language) {
        Documents.Reading reading = application.documents().reading(site.id());
        Set<String> tests = application.workbench().library().tests(site.id()).stream().map(SavedTest::name).collect(Collectors.toSet());
        Set<String> suites = application.workbench().library().suites(site.id()).stream().map(TestSuite::name).collect(Collectors.toSet());
        Map<String, Object> out = Json.obj();
        out.put("site", site.id());
        out.put("askFirst", application.documentsAskFirst());
        // the model names the site's pages, links and buttons from its map: an analysed site's proposals are better
        out.put("siteAnalysed", !application.siteMaps().forPrompt(site).analysedAt().isEmpty());
        Map<String, Object> read = Json.obj();
        read.put("document", reading.document());
        read.put("running", reading.running());
        read.put("done", reading.done());
        read.put("of", reading.of());
        read.put("note", reading.note().in(language));
        out.put("reading", read);
        out.put("documents", application.documents().list(site.id()).stream().map(document -> document(document, tests, suites)).toList());
        return out;
    }

    private static Map<String, Object> document(DocumentTests document, Set<String> tests, Set<String> suites) {
        Map<String, Object> out = Json.obj();
        out.put("name", document.name());
        out.put("file", document.file());
        out.put("partsUnread", document.partsUnread());
        out.put("suite", suites.contains(document.name()));
        out.put("proposals", document.proposals().stream().map(proposal -> {
            Map<String, Object> one = Json.obj();
            one.put("request", proposal.request());
            one.put("section", proposal.section());
            one.put("chosen", proposal.chosen());
            one.put("test", proposal.test());
            one.put("built", tests.contains(proposal.test()));
            return one;
        }).toList());
        return out;
    }
}
