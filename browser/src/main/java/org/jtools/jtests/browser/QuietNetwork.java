package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;

/**
 * Whether a page still loads something, for the site map, which waits for it at each of its moves: a site that keeps a
 * request open — a channel its server sends news on — never goes quiet, and each move would wait in vain. A request
 * still open once a wait has run out is known as one that stays open, and not waited for again unless it ends.
 */
final class QuietNetwork {

    /** How long nothing must be loading, and how long that is waited for at most. */
    private static final double QUIET_MS = 500, MOST_MS = 3_000;
    private static final double POLL_MS = 100;

    private final Map<Request, String> loading = new LinkedHashMap<>();
    /** The requests that stay open, by method and address without its query. */
    private final Set<String> staysOpen = new HashSet<>();

    /** Follows what the page loads, from now on. */
    void watch(Page page) {
        page.onRequest(request -> {
            if (!request.resourceType().equals("eventsource")) loading.put(request, request.method() + " " + request.url().replaceAll("[?#].*", ""));
        });
        page.onRequestFinished(request -> {
            String ended = loading.remove(request);
            if (ended != null) staysOpen.remove(ended);
        });
        // cancelled, as one left open is when the page goes: that it ended says nothing
        page.onRequestFailed(loading::remove);
    }

    /** Waits until the page loads nothing more, what stays open aside. */
    void await(Page page) {
        double quiet = 0;
        for (double waited = 0; waited < MOST_MS; waited += POLL_MS) {
            page.waitForTimeout(POLL_MS);
            quiet = staysOpen.containsAll(loading.values()) ? quiet + POLL_MS : 0;
            if (quiet >= QUIET_MS) return;
        }
        staysOpen.addAll(loading.values());
    }
}
