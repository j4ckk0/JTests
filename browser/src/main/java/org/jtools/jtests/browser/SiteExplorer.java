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
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Response;
import com.microsoft.playwright.WebSocketRoute;
import com.microsoft.playwright.options.LoadState;
import com.microsoft.playwright.options.WaitUntilState;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.port.Browser.OutlineForm;
import org.jtools.jtests.core.port.Browser.OutlineLink;
import org.jtools.jtests.core.port.Browser.OutlineOpener;
import org.jtools.jtests.core.port.Browser.OutlineWay;
import org.jtools.jtests.core.port.Browser.PageOutline;

/**
 * How a site's analysis moves about a page, on the browser's thread: a page visited or read, a link followed, a button
 * that opens a menu pressed, a form filled and sent — each the one the map vetted, found again —, and the site's
 * writes stopped while it explores.
 */
final class SiteExplorer {

    /** How long a link the site map follows may take to answer its click, and to load what it opens. */
    private static final double FOLLOW_MS = 3_000;
    /** The requests that only read: the others are cancelled once {@link #onlyRead} is asked. */
    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    /** An address of Engine.IO's, which Socket.IO sends its messages on when it has no WebSocket. */
    private static final Pattern LIVE_CHANNEL = Pattern.compile("[?&]EIO=\\d+&(.*&)?transport=polling(&|$)");
    /** How many cancelled writes are kept until they are asked for. */
    private static final int MAX_REFUSED = 50;

    /** The writes cancelled since {@link #takeRefusedWrites} was last asked: the guard's handler adds to it on Playwright's thread. */
    private final List<String> refused = new ArrayList<>();
    /** Whether the writes are cancelled: the guard, once set, stays on the page and lets them through when they are not. */
    private volatile boolean onlyReads;
    /** Whether a page visited may send what it sends on its own until it has opened, the writes cancelled from then on. */
    private volatile boolean opensFreely;
    /** Whether a page is being visited, nothing on it clicked yet. */
    private volatile boolean opening;
    private boolean guarded;
    private final QuietNetwork network = new QuietNetwork();
    /** The page whose network is followed; null before the first move. */
    private Page watched;

    private void followNetwork(Page page) {
        if (watched == page) return;
        network.watch(page);
        watched = page;
    }

    /** The page as it is once it has loaded, an image or a request that never ends aside. */
    private void settle(Page page) {
        followNetwork(page);
        try {
            page.waitForLoadState(LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(FOLLOW_MS));
        } catch (PlaywrightException stillLoading) {
            // read as it is
        }
        network.await(page);
        Settling.stableTree(page);
    }

    PageOutline visit(Page page, URI url) {
        followNetwork(page);
        opening = true;
        try {
            // the address it is at: loaded again — a route of the page (#/cart) would not be, its menus left open
            Response response = url.toString().equals(page.url()) ? again(page, url) : opened(page, url);
            settle(page);
            return PageOutliner.read(page, response == null ? 0 : response.status());
        } finally {
            opening = false;
        }
    }

    private static Response opened(Page page, URI url) {
        return page.navigate(url.toString(), new Page.NavigateOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
    }

    /**
     * The page loaded again; one that answered a form would send it again, which a browser that only reads refuses:
     * opened by its address then.
     */
    private static Response again(Page page, URI url) {
        try {
            return page.reload(new Page.ReloadOptions().setWaitUntil(WaitUntilState.DOMCONTENTLOADED));
        } catch (PlaywrightException refused) {
            try {
                // the browser's own page about it comes after the refusal, and would interrupt the next one
                page.waitForURL("chrome-error://**", new Page.WaitForURLOptions().setTimeout(FOLLOW_MS));
            } catch (PlaywrightException none) {
                // no such page: nothing to wait for
            }
            return opened(page, url);
        }
    }

    PageOutline outline(Page page) {
        settle(page);
        return PageOutliner.read(page, 0);
    }

    String follow(Page page, OutlineLink link) {
        // the link the map vetted, found again: never another that took its place
        List<OutlineLink> now = PageOutliner.read(page, 0).links();
        OutlineLink same = link.index() < now.size() && sameLink(now.get(link.index()), link) ? now.get(link.index())
                : now.stream().filter(other -> other.visible() && sameLink(other, link)).findFirst().orElse(null);
        if (same == null) return page.url();
        return ledBy(page, page.locator(PageOutliner.LINKS).nth(same.index()));
    }

    String follow(Page page, OutlineWay way) {
        List<OutlineWay> now = PageOutliner.read(page, 0).ways().stream()
                .filter(other -> other.name().equals(way.name()) && other.role().equals(way.role())).toList();
        if (now.isEmpty()) return page.url();
        OutlineWay same = now.stream().filter(other -> other.index() == way.index()).findFirst().orElse(now.getFirst());
        return ledBy(page, page.locator(PageOutliner.WAYS).nth(same.index()));
    }

    /** The address the browser is at once that element is clicked. */
    private static String ledBy(Page page, Locator element) {
        element.click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
        try {
            page.waitForLoadState(LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(FOLLOW_MS));
        } catch (PlaywrightException stillLoading) {
            // where it is going is what is asked, not that it has arrived
        }
        // a script's page changes its address a moment after the click
        page.waitForTimeout(Settling.STABLE_MS);
        // a link opening another tab: that tab closed, the map stays on its page
        for (Page other : page.context().pages()) if (other != page) other.close();
        return page.url();
    }

    PageOutline expand(Page page, OutlineOpener opener) {
        // the button the map vetted, found again: never another that took its place
        List<OutlineOpener> now = PageOutliner.read(page, 0).openers();
        OutlineOpener same = now.stream().filter(other -> other.index() == opener.index() && other.name().equals(opener.name())).findFirst()
                .or(() -> now.stream().filter(other -> other.name().equals(opener.name())).findFirst()).orElse(null);
        if (same != null) {
            page.locator(PageOutliner.OPENERS).nth(same.index()).click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
            // what it opens is drawn a moment after the click
            page.waitForTimeout(Settling.STABLE_MS);
            for (Page other : page.context().pages()) if (other != page) other.close();
        }
        settle(page);
        return PageOutliner.read(page, 0);
    }

    void onlyReadOnceOpened(Page page) {
        onlyRead(page);
        opensFreely = true;
    }

    /** Whether what the page sends goes: the page left for another, as a form sent does, is no page opening. */
    private boolean letsThrough(boolean aFormSent) {
        return !onlyReads || opensFreely && opening && !aFormSent;
    }

    void onlyRead(Page page) {
        onlyReads = true;
        opensFreely = false;
        if (guarded) return;
        guarded = true;
        BrowserContext context = page.context();
        context.route(url -> true, route -> {
            String method = route.request().method().toUpperCase(Locale.ROOT);
            if (letsThrough(route.request().isNavigationRequest() && !READS.contains(method))) {
                route.resume();
                return;
            }
            // a live channel's fallback, once its WebSocket goes nowhere: opened again and again, each left waiting
            if (LIVE_CHANNEL.matcher(route.request().url()).find()) {
                route.abort("blockedbyclient");
                return;
            }
            if (READS.contains(method)) {
                route.resume();
                return;
            }
            synchronized (refused) {
                // a site that posts on its own — its analytics — between two presses: its latest writes are enough
                if (refused.size() >= MAX_REFUSED) refused.removeFirst();
                refused.add(method + " " + pathOf(route.request().url()));
            }
            route.abort("blockedbyclient");
        });
        // a WebSocket not connected to the server: what the page sends on it goes nowhere; one a page opened with stays
        // connected, and what the page sends on it later is held
        context.routeWebSocket(url -> true, socket -> {
            if (!letsThrough(false)) return;
            WebSocketRoute server = socket.connectToServer();
            socket.onMessage(message -> {
                if (!letsThrough(false)) return;
                if (message.text() != null) server.send(message.text());
                else server.send(message.binary());
            });
        });
    }

    void letWrite() { onlyReads = false; }

    List<String> takeRefusedWrites() {
        synchronized (refused) {
            List<String> told = List.copyOf(refused);
            refused.clear();
            return told;
        }
    }

    PageOutline press(Page page, OutlineForm form, List<String> values, String button) throws BrowserException {
        // the form and the button the map read, found again: never others that took their place
        if (!PageOutliner.mark(page, form, button)) throw new BrowserException("The form or its button " + button + " is gone.");
        for (int i = 0; i < values.size() && i < form.fields().size(); i++) {
            if (values.get(i) == null || values.get(i).isEmpty()) continue;
            fill(page.locator("[" + PageOutliner.MARKED + "=f" + i + "]"), values.get(i));
        }
        page.locator("[" + PageOutliner.MARKED + "=b]").click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
        try {
            page.waitForLoadState(LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(FOLLOW_MS));
        } catch (PlaywrightException stillLoading) {
            // what it shows is read once it has settled
        }
        page.waitForTimeout(Settling.STABLE_MS);
        for (Page other : page.context().pages()) if (other != page) other.close();
        try {
            PageOutliner.unmark(page);
        } catch (PlaywrightException elsewhere) {
            // another page now: the marks went with the one pressed
        }
        settle(page);
        return PageOutliner.read(page, 0);
    }

    /** A field given a value as a person would: a box checked, a list's first choice picked, a text typed. */
    private static void fill(Locator field, String value) {
        try {
            String kind = (String) field.evaluate("(e) => e.tagName + ' ' + (e.type || '') + ' ' + (e.getAttribute('role') || '')");
            if (kind.startsWith("SELECT")) {
                String first = (String) field.evaluate("(e) => { const o = [...e.options].find((o) => o.value && !o.disabled); return o ? o.value : ''; }");
                if (!first.isEmpty()) field.selectOption(first);
            } else if (kind.startsWith("INPUT checkbox") || kind.startsWith("INPUT radio")) {
                field.check(new Locator.CheckOptions().setTimeout(FOLLOW_MS));
            } else if (kind.matches("\\S+ \\S* ?(checkbox|radio|switch|combobox)")) {
                field.click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
            } else {
                field.fill(value, new Locator.FillOptions().setTimeout(FOLLOW_MS));
            }
        } catch (PlaywrightException notFilled) {
            // a field that takes no value is left as it is: the button may still be pressed
        }
    }

    /** The path of a request's address: its query and route may hold what the page sends. */
    private static String pathOf(String url) {
        try {
            String path = URI.create(url).getPath();
            return path == null || path.isEmpty() ? "/" : path;
        } catch (IllegalArgumentException unreadable) {
            return url.replaceAll("[?#].*", "");
        }
    }

    private static boolean sameLink(OutlineLink one, OutlineLink other) {
        return one.name().equals(other.name()) && one.href().equals(other.href());
    }
}
