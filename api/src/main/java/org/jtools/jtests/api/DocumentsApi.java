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
import org.jtools.jtests.core.prompt.ProposalPrompt;
import org.jtools.jtests.core.workbench.SavedTest;
import org.jtools.jtests.core.workbench.Site;
import org.jtools.jtests.core.workbench.TestSuite;

/**
 * The routes of the suites proposed from documents: a document read — its file as it is —, the reading followed and
 * stopped, the tests proposed chosen, edited and started after a saved test, where a test stands among those chosen,
 * a document forgotten; whether a document must be let go to a model not on this computer first. Each answers the
 * site's documents, its sentences in the page's language. Build makes the chosen tests: {@link BuildApi#FROM_DOCUMENT}.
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
    /** {@code {"site", "document", "proposal": place, "request"}}: a proposal's request as the user changed it. */
    static final String EDIT = WebServer.API + "/documents/edit";
    /** {@code {"site", "document", "proposal": place, "after": test}}: the saved test a proposal starts after; empty for the site's first page. */
    static final String AFTER = WebServer.API + "/documents/after";
    /** {@code ?site=&test=}: where a test stands among those chosen from its document; {@code {}} when none proposed it. */
    static final String QUEUE = WebServer.API + "/documents/queue";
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
                .get(QUEUE, ex -> {
                    try {
                        Site site = application.workbench().sites().require(ex.query("site", ""));
                        return documents.queueOf(site.id(), ex.query("test", "")).map(place -> queue(place, application, site)).orElse(Json.obj());
                    } catch (JTestsException refused) {
                        Map<String, Object> out = Json.obj();
                        out.put("error", refused.said().in(ex.language()));
                        return Answer.json(409, out);
                    }
                })
                .post(EDIT, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    documents.edit(text(body, "site"), text(body, "document"), place(body), text(body, "request"));
                    return text(body, "site");
                }, application))
                .post(AFTER, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    documents.startAfter(text(body, "site"), text(body, "document"), place(body), text(body, "after"));
                    return text(body, "site");
                }, application))
                .post(DELETE, answer(ex -> {
                    Map<String, Object> body = ex.jsonObject();
                    documents.delete(text(body, "site"), text(body, "document"));
                    return text(body, "site");
                }, application));
    }

    /** The place of the proposal a call names; -1, refused, when it names none. */
    private static int place(Map<String, Object> body) {
        return body.get("proposal") instanceof Number number ? number.intValue() : -1;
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
     * the model chosen is a small one, the tests a proposal can start after, whether the site was analysed — its map is
     * what the model names the site's pages and buttons from —, the reading under way or the last — the document, how
     * many parts of how many, why it stopped short —, and what was proposed from each document — its file, how many
     * parts were left unread, whether its suite is made, and each test proposed: its request, the part it comes from,
     * whether it is chosen, its test's name, whether that test is built, and the saved test it starts after.
     */
    static Map<String, Object> documents(JTests application, Site site, Locale language) {
        Documents.Reading reading = application.documents().reading(site.id());
        Set<String> tests = application.workbench().library().tests(site.id()).stream().map(SavedTest::name).collect(Collectors.toSet());
        Set<String> suites = application.workbench().library().suites(site.id()).stream().map(TestSuite::name).collect(Collectors.toSet());
        Map<String, Object> out = Json.obj();
        out.put("site", site.id());
        out.put("askFirst", application.documentsAskFirst());
        // a small model leaves actions out of the tests it proposes: the page says so, and which models do better
        out.put("smallModel", application.documentsModelSmall());
        // the tests a proposal can start after: those whose steps Build can play
        out.put("continuable", application.workbench().library().tests(site.id()).stream().filter(SavedTest::demoable).map(SavedTest::name).toList());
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

    /**
     * Where a test stands among those chosen from its document: the document and its file, whether its suite is made,
     * the test's place ({@code position} of {@code of}), the next one's request (empty when none comes after it), and
     * how many chosen are not built but for this one, and whether this one is saved.
     */
    private static Map<String, Object> queue(Documents.InQueue place, JTests application, Site site) {
        Map<String, Object> out = Json.obj();
        out.put("document", place.document());
        out.put("file", place.file());
        out.put("suite", application.workbench().library().suites(site.id()).stream().anyMatch(suite -> suite.name().equals(place.document())));
        out.put("position", place.position());
        out.put("of", place.of());
        out.put("next", place.nextRequest());
        out.put("unbuilt", place.unbuilt());
        out.put("saved", place.saved());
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
            one.put("after", proposal.after());
            // its actions as Build takes them, one per line in the edit form: the page never splits a request itself
            one.put("actions", ProposalPrompt.actions(proposal.request()));
            return one;
        }).toList());
        return out;
    }
}
