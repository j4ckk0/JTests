package org.jtools.jtests.core.document;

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
import java.util.Map;

import org.jtools.framework.support.Json;

/**
 * What was proposed from a document: its name — the suite's the tests built from it go in —, the file it was read
 * from, the tests proposed, and how many of its parts were left unread, once enough tests were proposed or the reading
 * was stopped. Never the document itself: it may say what the site's owner would not publish.
 */
public record DocumentTests(String name, String file, List<ProposedTest> proposals, int partsUnread) {

    public DocumentTests {
        proposals = List.copyOf(proposals);
    }

    /** The same, the proposal at that place replaced. */
    DocumentTests with(int index, ProposedTest proposal) {
        List<ProposedTest> changed = new ArrayList<>(proposals);
        changed.set(index, proposal);
        return new DocumentTests(name, file, changed, partsUnread);
    }

    Map<String, Object> json() {
        Map<String, Object> json = Json.obj();
        json.put("file", file);
        json.put("partsUnread", partsUnread);
        json.put("proposals", proposals.stream().map(proposal -> {
            Map<String, Object> one = Json.obj();
            one.put("request", proposal.request());
            one.put("section", proposal.section());
            one.put("chosen", proposal.chosen());
            one.put("test", proposal.test());
            one.put("after", proposal.after());
            return one;
        }).toList());
        return json;
    }

    /** As written in the workspace; a request read there is a proposal again, which the user ticks before Build is asked it. */
    static DocumentTests of(String name, Map<?, ?> json) {
        List<ProposedTest> proposals = json.get("proposals") instanceof List<?> list ? list.stream().filter(Map.class::isInstance)
                .map(Map.class::cast).map(one -> new ProposedTest(text(one.get("request")), text(one.get("section")),
                        Boolean.TRUE.equals(one.get("chosen")), text(one.get("test")), text(one.get("after"))))
                .filter(one -> !one.request().isBlank()).toList() : List.of();
        int unread = json.get("partsUnread") instanceof Number number ? number.intValue() : 0;
        return new DocumentTests(name, text(json.get("file")), proposals, unread);
    }

    private static String text(Object value) { return value == null ? "" : String.valueOf(value); }
}
