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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.microsoft.playwright.Page;
import com.microsoft.playwright.Request;
import com.microsoft.playwright.Response;

import org.jtools.jtests.core.LoginLimit;
import org.jtools.jtests.core.port.Browser.PageReaction;
import org.jtools.jtests.core.port.Browser.TooManyRequests;

/**
 * Follows what a page does that its content does not keep — the status of each page it is served, the dialogs it
 * opens, the errors its scripts write, its own site's requests that fail — and reads, when asked, what it shows of how
 * it took a step. Every event comes on the browser's owner thread, as the calls that read them do.
 */
final class ReactionWatcher {

    /** At most this many of each kind of event kept between two readings: a page that loops writes no more. */
    static final int KEPT = 20;
    /** A text of the page cut to this many characters: a message, not a page. */
    static final int TEXT_LENGTH = 200;

    private static final String SCRIPT = """
            (length) => {
              const shown = (e) => !!(e.offsetWidth || e.offsetHeight || e.getClientRects().length) && getComputedStyle(e).visibility !== 'hidden';
              const text = (e) => (e.innerText || e.textContent || '').replace(/\\s+/g, ' ').trim().slice(0, length);
              const unique = (list) => [...new Set(list.filter((t) => t))].slice(0, 10);
              const nameOf = (e) => (e.labels && e.labels.length ? text(e.labels[0]) : '') || e.getAttribute('aria-label')
                || e.getAttribute('placeholder') || e.name || e.id || e.tagName.toLowerCase();
              const wrong = (e) => e.matches(':invalid') || e.getAttribute('aria-invalid') === 'true';
              return {
                title: document.title.slice(0, length),
                headings: unique([...document.querySelectorAll('h1, h2')].filter(shown).map(text)),
                messages: [...new Map([...document.querySelectorAll('[role=alert], [role=status], [aria-live=assertive], [aria-live=polite], output')]
                  .filter(shown).filter((e) => text(e)).map((e) => [text(e), /^[a-z]+$/.test(e.getAttribute('role') || '') ? '[role="' + e.getAttribute('role') + '"]'
                    : /^[a-z]+$/.test(e.getAttribute('aria-live') || '') ? '[aria-live="' + e.getAttribute('aria-live') + '"]' : e.tagName.toLowerCase()])).entries()]
                  .slice(0, 10).map(([text, element]) => ({ text, element })),
                invalid: unique([...document.querySelectorAll('input, select, textarea')].filter((e) => shown(e) && wrong(e))
                  .map((e) => nameOf(e) + (e.validationMessage ? ': ' + e.validationMessage.slice(0, length) : ''))),
              };
            }
            """;

    private int status;
    /** The seconds a 429, too many requests, asks to wait, 0 when there is none: the page's own, and a request's since last asked. */
    private int pageRefusedFor, requestRefusedFor;
    private final List<String> dialogs = new ArrayList<>();
    private final List<String> scriptErrors = new ArrayList<>();
    private final List<String> failedRequests = new ArrayList<>();

    /** Follows that page from now on. A dialog is dismissed, and a page left when it asks, as Playwright does when nobody listens. */
    void watch(Page page) {
        page.onResponse(response -> {
            heedTooManyRequests(page, response);
            if (response.request().isNavigationRequest()) {
                if (response.frame() == page.mainFrame()) status = response.status();
            } else if (response.status() >= 400 && sameSite(page, response.request())) {
                keep(failedRequests, request(response.request()) + " → " + response.status());
            }
        });
        page.onRequestFailed(request -> {
            if (!request.isNavigationRequest() && sameSite(page, request)) keep(failedRequests, request(request) + " → no answer");
        });
        page.onDialog(dialog -> {
            // "Leave this page?", asked by the browser once something was typed: the step leaves it, as a saved test does
            if (dialog.type().equals("beforeunload")) {
                dialog.accept();
                return;
            }
            keep(dialogs, dialog.message());
            dialog.dismiss();
        });
        // a resource the page could not load is the browser's line, not the script's: the status says it already
        page.onConsoleMessage(message -> {
            if ("error".equals(message.type()) && !message.text().startsWith("Failed to load resource")) keep(scriptErrors, message.text());
        });
        page.onPageError(error -> keep(scriptErrors, error));
    }

    /** Notes a 429 that can be a login's: the page itself, or what it sends to its own site, a read left out. */
    private void heedTooManyRequests(Page page, Response response) {
        Request request = response.request();
        boolean refused = response.status() == 429;
        if (request.isNavigationRequest() && response.frame() == page.mainFrame()) {
            pageRefusedFor = refused ? secondsAsked(response) : 0;
        } else if (refused && !request.method().equals("GET") && sameSite(page, request)) {
            requestRefusedFor = secondsAsked(response);
        }
    }

    /** What {@code Retry-After} says when it is a number of seconds, {@link LoginLimit#WAIT_SECONDS} otherwise. */
    private static int secondsAsked(Response response) {
        String asked = response.headers().get("retry-after");
        return asked != null && asked.strip().matches("[1-9]\\d{0,5}") ? Integer.parseInt(asked.strip()) : LoginLimit.WAIT_SECONDS;
    }

    /** Whether a request was refused with 429 since last asked, the page itself apart. */
    boolean refusedARequest() { return requestRefusedFor > 0; }

    /** What was refused with 429 since last asked; the page the browser is on stays refused until it is left. */
    TooManyRequests takeTooManyRequests() {
        TooManyRequests taken = new TooManyRequests(pageRefusedFor > 0, Math.max(pageRefusedFor, requestRefusedFor));
        requestRefusedFor = 0;
        return taken;
    }

    /** What the page shows now, once settled, and what it did since last asked; forgotten once read. */
    PageReaction read(Page page) {
        // what a page's scripts show after it has loaded — a refusal a fetch brings — is part of how it took the step
        Settling.ariaTree(page);
        Map<?, ?> read = (Map<?, ?>) page.evaluate(SCRIPT, TEXT_LENGTH);
        List<Map<?, ?>> messages = read.get("messages") instanceof List<?> shown
                ? shown.stream().filter(Map.class::isInstance).<Map<?, ?>>map(Map.class::cast).toList() : List.of();
        PageReaction reaction = new PageReaction(page.url(), status, (String) read.get("title"), texts(read.get("headings")),
                messages.stream().map(message -> String.valueOf(message.get("text"))).toList(),
                messages.stream().map(message -> String.valueOf(message.get("element"))).toList(), texts(read.get("invalid")), List.copyOf(dialogs), List.copyOf(scriptErrors),
                List.copyOf(failedRequests));
        status = 0;
        dialogs.clear();
        scriptErrors.clear();
        failedRequests.clear();
        return reaction;
    }

    /**
     * Whether a request goes to the page's own site: another's — an advert, a tracker, a font —, refused or blocked, is
     * not the site's error, and says nothing of how it took a step.
     */
    private static boolean sameSite(Page page, Request request) {
        try {
            return sameSite(URI.create(page.url()).getHost(), URI.create(request.url()).getHost());
        } catch (IllegalArgumentException unreadable) {
            return false;
        }
    }

    /**
     * Whether two hosts are one site's: the same, or under the same domain — its API at {@code api.shop.example} for its
     * pages at {@code www.shop.example}. A site's error wrongly kept costs little: one the test's own pages also have
     * is not counted against a variant.
     */
    static boolean sameSite(String page, String request) {
        if (page == null || request == null) return false;
        if (page.equalsIgnoreCase(request)) return true;
        // an address by its number has no domain
        if (page.matches("[0-9.:\\[\\]]+") || request.matches("[0-9.:\\[\\]]+")) return false;
        return domain(page).equalsIgnoreCase(domain(request));
    }

    /** A host's last two labels: {@code shop.example} for {@code www.shop.example}. */
    private static String domain(String host) {
        String[] labels = host.split("\\.");
        return labels.length <= 2 ? host : labels[labels.length - 2] + "." + labels[labels.length - 1];
    }

    /** A request by its method and path, never its query: {@code POST /api/transfers}. */
    private static String request(Request request) {
        try {
            return request.method() + " " + URI.create(request.url()).getRawPath();
        } catch (IllegalArgumentException unreadable) {
            return request.method();
        }
    }

    private static void keep(List<String> events, String text) {
        if (events.size() < KEPT) events.add(text == null ? "" : text.length() > TEXT_LENGTH ? text.substring(0, TEXT_LENGTH) : text);
    }

    private static List<String> texts(Object list) {
        return list instanceof List<?> items ? items.stream().map(String::valueOf).toList() : List.of();
    }
}
