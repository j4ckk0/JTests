package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests browser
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

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Logger;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ServiceWorkerPolicy;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.script.PlaywrightTestWriter;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * The browser of Build or of a site's analysis, on Playwright for Java: one Chromium, Chrome or Edge — a window, or
 * out of sight —, one page. Playwright's objects belong to the thread that made them, while the server's requests come
 * on threads of their own; so every call is handed to the one thread this browser owns, and waited for. No trace nor
 * video is recorded: the page holds the user's data.
 */
public final class PlaywrightBrowser implements Browser {

    /** How long Playwright waits for an element or a page before it gives up, in milliseconds. */
    static final double TIMEOUT_MS = 15_000;
    /** How long a page is waited for to settle before it is read, and how long its tree must stay the same. */
    private static final double SETTLE_MS = 3_000, STABLE_MS = 300;
    /** How long a link the site map follows may take to answer its click, and to load what it opens. */
    private static final double FOLLOW_MS = 3_000;
    private static final Logger LOG = Logger.getLogger(PlaywrightBrowser.class.getName());

    private final ExecutorService owner = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "jtests-browser");
        thread.setDaemon(true);
        return thread;
    });
    private Playwright playwright;
    private com.microsoft.playwright.Browser browser;
    private Page page;
    /** The session's login: a target's text may hold its placeholders, as the scrubbed page showed them to the model. */
    private Credentials credentials = Credentials.none();
    /** The pointer a demo shows: where it stopped, for the next step's glide. */
    private final DemoPointer pointer = new DemoPointer();
    /** How long a demo takes over each letter it types. */
    static final int TYPING_DELAY_MS = 110;
    /** The requests that only read: the others are cancelled once {@link #onlyRead} is asked. */
    private static final Set<String> READS = Set.of("GET", "HEAD", "OPTIONS");
    /** The writes cancelled since {@link #writesRefused} was last asked: the guard's handler adds to it on Playwright's thread. */
    private final List<String> refused = new ArrayList<>();
    /** How many cancelled writes are kept until they are asked for. */
    private static final int MAX_REFUSED = 50;

    /** Whether the browser has a window the user sees: launched visible, and not always out of sight. */
    private boolean windowed;
    /** While the user shows the test what to do. */
    private volatile boolean showing;
    /** The actions the page tells, put here on the owner's thread and taken by {@link #shownDrain}. */
    private final java.util.concurrent.LinkedBlockingQueue<String> shownQueue = new java.util.concurrent.LinkedBlockingQueue<>();
    /** The recorder's script and its binding, once in the window: they cannot be taken off. */
    private boolean recorderInstalled;
    /** How long the owner waits for the page's events at a time while showing: the other calls go between. */
    private static final double SHOWING_PUMP_MS = 100;
    /** How long Done waits for the last actions told to become steps. */
    private static final long DRAIN_WAIT_MS = 5_000;
    /** The page went elsewhere while showing: its origin's mark set at the owner's next turn. */
    private volatile boolean markAgain;
    /** The thread that hands the actions told to the consumer. */
    private volatile Thread shownDrain;

    private PlaywrightBrowser() {}

    /**
     * Which browser a guide runs in: Playwright's own Chromium, deployed with the project, or a Chrome or Edge
     * already installed on this computer — started with a profile of its own, without its extensions, and nothing
     * installed in it.
     */
    public enum Channel {
        CHROMIUM(null), CHROME("chrome"), MSEDGE("msedge");

        private final String playwrightName;

        Channel(String playwrightName) { this.playwrightName = playwrightName; }

        public static Channel named(String name) {
            for (Channel channel : values()) if (channel.name().equalsIgnoreCase(name)) return channel;
            throw new IllegalArgumentException(name + ": chromium, chrome or msedge");
        }
    }

    /** What opens Playwright's Chromium; {@code alwaysHeadless}, never a window: the tests. */
    public static Browser.Launcher launcher(PlaywrightInstallation installation, boolean alwaysHeadless) {
        return launcher(installation, alwaysHeadless, Channel.CHROMIUM);
    }

    /**
     * What opens a browser of that channel: a window when one is asked for, unless {@code alwaysHeadless}; and, for the
     * site map, a browser out of sight in which no service worker runs — a request a service worker made would escape
     * {@link #onlyRead}.
     */
    public static Browser.Launcher launcher(PlaywrightInstallation installation, boolean alwaysHeadless, Channel channel) {
        return new Browser.Launcher() {
            @Override
            public Browser launch(boolean visible) throws BrowserException {
                return opened(installation, alwaysHeadless || !visible, channel, ServiceWorkerPolicy.ALLOW);
            }

            @Override
            public Browser launchToMap() throws BrowserException {
                return opened(installation, true, channel, ServiceWorkerPolicy.BLOCK);
            }
        };
    }

    private static Browser opened(PlaywrightInstallation installation, boolean headless, Channel channel, ServiceWorkerPolicy serviceWorkers)
            throws BrowserException {
        PlaywrightBrowser opened = new PlaywrightBrowser();
        try {
            opened.onOwner(() -> {
                opened.playwright = Playwright.create(new Playwright.CreateOptions().setEnv(installation.environment()));
                opened.browser = opened.playwright.chromium().launch(
                        new BrowserType.LaunchOptions().setHeadless(headless).setChannel(channel.playwrightName));
                // a visible window: the page as large as the user makes it; none: a laptop's screen
                BrowserContext context = opened.browser.newContext((headless
                        ? new com.microsoft.playwright.Browser.NewContextOptions().setViewportSize(1280, 800)
                        : new com.microsoft.playwright.Browser.NewContextOptions().setViewportSize(null)).setServiceWorkers(serviceWorkers));
                opened.page = context.newPage();
                opened.page.setDefaultTimeout(TIMEOUT_MS);
                opened.windowed = !headless;
                return null;
            });
        } catch (BrowserException failure) {
            opened.close();
            throw failure;
        }
        LOG.info(() -> channel.name().toLowerCase(Locale.ROOT) + " opened" + (headless ? ", headless" : "")
                + (serviceWorkers == ServiceWorkerPolicy.BLOCK ? ", without service workers" : ""));
        return opened;
    }

    @Override
    public Login open(URI url, Credentials credentials) throws BrowserException {
        return onOwner(() -> {
            this.credentials = credentials;
            page.navigate(url.toString());
            page.waitForLoadState();
            return credentials.isEmpty() ? new Login(true, java.util.List.of(), org.jtools.jtests.core.Said.of("login.openedWithout"))
                    : LoginFormFiller.logIn(page, credentials);
        });
    }

    @Override
    public void openForLoginByHand(URI url, Credentials credentials) throws BrowserException {
        onOwner(() -> {
            this.credentials = credentials;
            page.navigate(url.toString());
            page.waitForLoadState();
            return null;
        });
    }

    @Override
    public PageSnapshot snapshot() throws BrowserException {
        return onOwner(() -> {
            String tree = settledAriaTree();
            return new PageSnapshot(page.url(), page.title(), tree, ElementLister.list(page));
        });
    }

    @Override
    public boolean asksForLogin() throws BrowserException {
        return onOwner(() -> page.locator(PlaywrightTestWriter.PASSWORD_FIELD).count() > 0);
    }

    @Override
    public Login logIn(Credentials credentials) throws BrowserException {
        return onOwner(() -> {
            this.credentials = credentials;
            return LoginFormFiller.logIn(page, credentials);
        });
    }

    @Override
    public PageDom dom() throws BrowserException {
        return onOwner(() -> DomReader.read(page));
    }

    @Override
    public byte[] screenshot() throws BrowserException {
        return onOwner(() -> page.screenshot());
    }

    @Override
    public int count(Target target) throws BrowserException {
        return onOwner(() -> locator(target).count());
    }

    @Override
    public void highlight(BrowserStep step, int number) throws BrowserException {
        onOwner(() -> {
            StepHighlighter.draw(page, step.target() == null ? null : locator(step.target()).first(), number, step.caption());
            return null;
        });
    }

    @Override
    public void clearHighlight() throws BrowserException {
        onOwner(() -> {
            StepHighlighter.clear(page);
            return null;
        });
    }

    @Override
    public void bringToFront() throws BrowserException {
        onOwner(() -> {
            page.bringToFront();
            return null;
        });
    }

    @Override
    public void show(BrowserStep step) throws BrowserException {
        if (step.target() == null) {
            perform(step);
            return;
        }
        onOwner(() -> {
            String value = credentials.fillIn(step.value());
            Locator element = locator(step.target()).first();
            pointer.glideTo(page, element);
            switch (step.action()) {
                case CLICK, TICK, UNTICK -> pointer.ripple(page);
                default -> { }
            }
            if (step.action() == StepAction.FILL) {
                // typed letter by letter, as a person would
                element.fill("");
                element.pressSequentially(value, new Locator.PressSequentiallyOptions().setDelay(TYPING_DELAY_MS));
                page.waitForLoadState();
            } else {
                act(step, element, value);
            }
            return null;
        });
    }

    @Override
    public void perform(BrowserStep step) throws BrowserException {
        onOwner(() -> {
            String value = credentials.fillIn(step.value());
            act(step, step.target() == null ? null : locator(step.target()).first(), value);
            return null;
        });
    }

    /** Does the step on its element, on the owner thread, then waits for the page it leads to. */
    private void act(BrowserStep step, Locator element, String value) {
        switch (step.action()) {
            case NAVIGATE -> page.navigate(value);
            case CLICK -> element.click();
            case FILL -> element.fill(value);
            case SELECT -> element.selectOption(value);
            case TICK -> element.check();
            case UNTICK -> element.uncheck();
            case PRESS -> element.press(value);
            case HOVER -> element.hover();
            // a check that does not hold is the step's failure, said with what was expected: it is not recorded
            case EXPECT_VISIBLE -> expect(() -> PlaywrightAssertions.assertThat(element).isVisible(),
                    step.target().describe() + " is not visible");
            case EXPECT_TEXT -> expect(() -> PlaywrightAssertions.assertThat(element).containsText(value),
                    step.target().describe() + " does not contain \"" + step.value() + "\"");
        }
        page.waitForLoadState();
    }

    @Override
    public boolean hasWindow() { return windowed; }

    @Override
    public void startShowing(java.util.function.Consumer<Shown> shown) throws BrowserException {
        if (showing) return;
        onOwner(() -> {
            if (!recorderInstalled) {
                BrowserContext context = page.context();
                // the page's actions, handed on as they come: Playwright tells them on this thread, which must not wait
                context.exposeBinding(ShowingRecorder.BINDING, (source, args) -> {
                    if (showing && source.page() == page && args.length == 1) shownQueue.add(String.valueOf(args[0]));
                    return null;
                });
                context.addInitScript(ShowingRecorder.SCRIPT);
                page.onClose(closed -> {
                    if (showing) shownQueue.add("{\"kind\":\"closed\"}");
                });
                // the mark is the origin's: a page of another one is marked once it is there
                page.onFrameNavigated(frame -> {
                    if (showing && frame == page.mainFrame()) markAgain = true;
                });
                recorderInstalled = true;
            }
            page.evaluate(ShowingRecorder.START);
            page.evaluate(ShowingRecorder.SCRIPT);
            return null;
        });
        shownQueue.clear();
        showing = true;
        shownDrain = Thread.ofVirtual().name("jtests-shown").start(() -> {
            while (showing || !shownQueue.isEmpty()) {
                try {
                    String said = shownQueue.poll(200, java.util.concurrent.TimeUnit.MILLISECONDS);
                    if (said == null) continue;
                    Shown action = ShowingRecorder.read(said);
                    if (action.kind() == Shown.Kind.CLOSED) showing = false;
                    shown.accept(action);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    return;
                } catch (RuntimeException unreadable) {
                    LOG.warning(() -> "an action shown not read: " + unreadable.getMessage());
                }
            }
        });
        owner.submit(this::pumpShown);
    }

    /**
     * While showing, the owner waits for the page's events a moment at a time — Playwright tells them only to a thread
     * inside one of its calls —, then gives its turn to the other calls, and waits again.
     */
    private void pumpShown() {
        if (!showing) return;
        if (markAgain) {
            markAgain = false;
            try {
                page.evaluate(ShowingRecorder.START);
            } catch (PlaywrightException navigating) {
                // the page still loads: marked at the next turn
                markAgain = !page.isClosed();
            }
        }
        try {
            page.waitForTimeout(SHOWING_PUMP_MS);
        } catch (PlaywrightException gone) {
            // the window closed, or the browser: the page said so, or nothing more will come
            if (page.isClosed()) shownQueue.add("{\"kind\":\"closed\"}");
            showing = false;
            return;
        }
        try {
            if (showing) owner.submit(this::pumpShown);
        } catch (java.util.concurrent.RejectedExecutionException closed) {
            showing = false;
        }
    }

    /**
     * The field the user was typing in told first, then every action told handed to the consumer before this returns
     * (waited for up to {@link #DRAIN_WAIT_MS}) — unless the consumer itself asks, on the drain's thread.
     */
    @Override
    public void finishShowing() {
        if (!showing) return;
        try {
            onOwner(() -> {
                if (!page.isClosed()) page.evaluate(ShowingRecorder.FLUSH);
                return null;
            });
        } catch (BrowserException gone) {
            // the window is closed: nothing more to tell
        }
        stopShowing();
        Thread drain = shownDrain;
        if (drain == null || drain == Thread.currentThread()) return;
        try {
            drain.join(DRAIN_WAIT_MS);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void stopShowing() {
        if (!showing) return;
        showing = false;
        try {
            onOwner(() -> {
                if (!page.isClosed()) page.evaluate(ShowingRecorder.STOP);
                return null;
            });
        } catch (BrowserException gone) {
            // the window is closed: nothing records there
        }
    }

    @Override
    public void close() {
        showing = false;
        try {
            onOwner(() -> {
                if (playwright != null) playwright.close();   // its browsers and pages with it
                return null;
            });
        } catch (BrowserException ignored) {
            // closing what is already gone: nothing is left open
        } finally {
            owner.shutdown();
        }
    }

    @Override
    public PageOutline visit(URI url) throws BrowserException {
        return onOwner(() -> {
            // the address it is at: loaded again — a route of the page (#/cart) would not be, its menus left open
            com.microsoft.playwright.Response response = url.toString().equals(page.url()) ? page.reload() : page.navigate(url.toString());
            settledAriaTree();
            return PageOutliner.read(page, response == null ? 0 : response.status());
        });
    }

    @Override
    public PageOutline outline() throws BrowserException {
        return onOwner(() -> {
            settledAriaTree();
            return PageOutliner.read(page, 0);
        });
    }

    @Override
    public String follow(OutlineLink link) throws BrowserException {
        return onOwner(() -> {
            // the link the map vetted, found again: never another that took its place
            java.util.List<OutlineLink> now = PageOutliner.read(page, 0).links();
            OutlineLink same = link.index() < now.size() && sameLink(now.get(link.index()), link) ? now.get(link.index())
                    : now.stream().filter(other -> other.visible() && sameLink(other, link)).findFirst().orElse(null);
            if (same == null) return page.url();
            page.locator(PageOutliner.LINKS).nth(same.index()).click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
            try {
                page.waitForLoadState(com.microsoft.playwright.options.LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(FOLLOW_MS));
            } catch (PlaywrightException stillLoading) {
                // where it is going is what is asked, not that it has arrived
            }
            // a script's page changes its address a moment after the click
            page.waitForTimeout(STABLE_MS);
            // a link opening another tab: that tab closed, the map stays on its page
            for (Page other : page.context().pages()) if (other != page) other.close();
            return page.url();
        });
    }

    @Override
    public PageOutline open(OutlineOpener opener) throws BrowserException {
        return onOwner(() -> {
            // the button the map vetted, found again: never another that took its place
            java.util.List<OutlineOpener> now = PageOutliner.read(page, 0).openers();
            OutlineOpener same = now.stream().filter(other -> other.index() == opener.index() && other.name().equals(opener.name())).findFirst()
                    .or(() -> now.stream().filter(other -> other.name().equals(opener.name())).findFirst()).orElse(null);
            if (same != null) {
                page.locator(PageOutliner.OPENERS).nth(same.index()).click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
                // what it opens is drawn a moment after the click
                page.waitForTimeout(STABLE_MS);
                for (Page other : page.context().pages()) if (other != page) other.close();
            }
            settledAriaTree();
            return PageOutliner.read(page, 0);
        });
    }

    @Override
    public String address() throws BrowserException {
        return onOwner(() -> page.url());
    }

    @Override
    public void onlyRead() throws BrowserException {
        onOwner(() -> {
            BrowserContext context = page.context();
            context.route(url -> true, route -> {
                String method = route.request().method().toUpperCase(Locale.ROOT);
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
            // a WebSocket never connected to the server: what the page sends on it goes nowhere
            context.routeWebSocket(url -> true, socket -> {});
            return null;
        });
    }

    @Override
    public List<String> writesRefused() {
        synchronized (refused) {
            List<String> told = List.copyOf(refused);
            refused.clear();
            return told;
        }
    }

    @Override
    public PageOutline press(OutlineForm form, List<String> values, String button) throws BrowserException {
        return onOwner(() -> {
            // the form and the button the map read, found again: never others that took their place
            if (!PageOutliner.mark(page, form, button)) throw new BrowserException("The form or its button " + button + " is gone.");
            for (int i = 0; i < values.size() && i < form.fields().size(); i++) {
                if (values.get(i) == null || values.get(i).isEmpty()) continue;
                fill(page.locator("[" + PageOutliner.MARKED + "=f" + i + "]"), values.get(i));
            }
            page.locator("[" + PageOutliner.MARKED + "=b]").click(new Locator.ClickOptions().setTimeout(FOLLOW_MS));
            try {
                page.waitForLoadState(com.microsoft.playwright.options.LoadState.LOAD, new Page.WaitForLoadStateOptions().setTimeout(FOLLOW_MS));
            } catch (PlaywrightException stillLoading) {
                // what it shows is read once it has settled
            }
            page.waitForTimeout(STABLE_MS);
            for (Page other : page.context().pages()) if (other != page) other.close();
            try {
                PageOutliner.unmark(page);
            } catch (PlaywrightException elsewhere) {
                // another page now: the marks went with the one pressed
            }
            settledAriaTree();
            return PageOutliner.read(page, 0);
        });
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

    /**
     * The page's ARIA tree once it has settled: the network quiet (or 3 s), then the same tree twice in a row (or 3 s more)
     * — what a page's scripts draw after it has loaded must be in what the model reads.
     */
    private String settledAriaTree() {
        try {
            page.waitForLoadState(com.microsoft.playwright.options.LoadState.NETWORKIDLE, new Page.WaitForLoadStateOptions().setTimeout(SETTLE_MS));
        } catch (PlaywrightException stillBusy) {
            // a page that keeps polling never goes quiet: its tree is compared instead
        }
        String tree = page.locator("body").ariaSnapshot();
        long until = System.currentTimeMillis() + (long) SETTLE_MS;
        while (System.currentTimeMillis() < until) {
            page.waitForTimeout(STABLE_MS);
            String again = page.locator("body").ariaSnapshot();
            if (again.equals(tree)) return tree;
            tree = again;
        }
        return tree;
    }

    /** Runs a Playwright assertion; when it does not hold, says so in the words given (the placeholders, never the login). */
    private static void expect(Runnable assertion, String otherwise) {
        try {
            assertion.run();
        } catch (AssertionError failed) {
            throw new IllegalStateException("The check does not hold: " + otherwise + ".");
        }
    }

    /**
     * A failure in a sentence: the first line of its message — Playwright's own, when it wraps it as
     * {@code Error { message='…' }} — for a person, not the call log under it.
     */
    static String readable(Throwable failure) {
        String message = failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage();
        java.util.regex.Matcher inner = java.util.regex.Pattern.compile("message='([^\\n']+)").matcher(message);
        if (message.startsWith("Error {") && inner.find()) return inner.group(1).strip();
        return message.lines().filter(line -> !line.isBlank()).findFirst().orElse(message).strip();
    }

    /** For the tests: something done on the page as a person would, on the browser's thread — an Alt+click. */
    void onPage(java.util.function.Consumer<Page> act) throws BrowserException {
        onOwner(() -> {
            act.accept(page);
            return null;
        });
    }

    /** The target as PlaywrightTestWriter writes it in the test: exact names, its placeholders filled with the session's login. */
    Locator locator(Target target) {
        String text = credentials.fillIn(target.text());
        return switch (target.kind()) {
            case ROLE -> page.getByRole(AriaRole.valueOf(target.role().toUpperCase(Locale.ROOT)),
                    new Page.GetByRoleOptions().setName(text).setExact(true));
            case LABEL -> page.getByLabel(text, new Page.GetByLabelOptions().setExact(true));
            case TEXT -> page.getByText(text, new Page.GetByTextOptions().setExact(true));
            case PLACEHOLDER -> page.getByPlaceholder(text, new Page.GetByPlaceholderOptions().setExact(true));
            case TEST_ID -> page.getByTestId(text);
            case CSS -> page.locator(text);
        };
    }

    /**
     * Runs a call on the browser's thread and waits for it. Playwright's failure becomes a BrowserException of its
     * first line: the rest is its call log, which a person does not need.
     */
    private <T> T onOwner(Callable<T> call) throws BrowserException {
        try {
            return owner.submit(call).get();
        } catch (ExecutionException failed) {
            Throwable cause = failed.getCause();
            if (LOG.isLoggable(java.util.logging.Level.FINE)) {
                java.io.StringWriter trace = new java.io.StringWriter();
                cause.printStackTrace(new java.io.PrintWriter(trace));
                LOG.fine(credentials.scrub(trace.toString()));
            }
            String message = readable(cause);
            throw new BrowserException((cause instanceof PlaywrightException ? "The browser: " : "") + message, cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BrowserException("Interrupted while the browser was working.");
        } catch (java.util.concurrent.RejectedExecutionException closed) {
            throw new BrowserException("The browser is closed: connect again.");
        }
    }
}
