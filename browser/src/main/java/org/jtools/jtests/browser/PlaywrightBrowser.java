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

import java.io.PrintWriter;
import java.io.StringWriter;
import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.microsoft.playwright.BrowserContext;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.JSHandle;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import com.microsoft.playwright.Screencast;
import com.microsoft.playwright.assertions.PlaywrightAssertions;
import com.microsoft.playwright.options.AriaRole;
import com.microsoft.playwright.options.ScreenshotType;
import com.microsoft.playwright.options.ServiceWorkerPolicy;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.FailureSummary;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.port.Browser;
import org.jtools.jtests.core.port.Browsers;
import org.jtools.jtests.core.script.JUnitTestWriter;
import org.jtools.jtests.core.step.BrowserStep;
import org.jtools.jtests.core.step.RunNumber;
import org.jtools.jtests.core.step.StepAction;
import org.jtools.jtests.core.step.Target;

/**
 * The browser of Build or of a site's analysis, on Playwright for Java: one Chromium, Chrome or Edge — a window, or
 * out of sight —, one page. Playwright's objects belong to the thread that made them, while the server's requests come
 * on threads of their own; so every call is handed to the one thread this browser owns, and waited for. No trace nor
 * video is recorded — the page holds the user's data —; frames are taken only while a demo is filmed
 * ({@link #startFilming}).
 */
public final class PlaywrightBrowser implements Browser {

    /** How long Playwright waits for an element or a page before it gives up, in milliseconds. */
    static final double TIMEOUT_MS = 15_000;
    private static final Logger LOG = Logger.getLogger(PlaywrightBrowser.class.getName());

    private final ExecutorService owner = Executors.newSingleThreadExecutor(task -> {
        Thread thread = new Thread(task, "jtests-browser");
        thread.setDaemon(true);
        return thread;
    });
    private Playwright playwright;
    private com.microsoft.playwright.Browser browser;
    private Page page;
    /** The page whose frames are handed while a demo is filmed, and to what; null when none is. */
    private Page filmed;
    private Consumer<Frame> filmedTo;
    /** The session's login: a target's text may hold its placeholders, as the scrubbed page showed them to the model. */
    private Credentials credentials = Credentials.none();
    /** What {@link BrowserStep#RUN} stands for, drawn each time the site is opened anew: a test played again is another run. */
    private String runNumber = RunNumber.draw();
    /** The pointer a demo shows: where it stopped, for the next step's glide. */
    private final DemoPointer pointer = new DemoPointer();
    /** How long a demo takes over each letter it types. */
    static final int TYPING_DELAY_MS = 110;
    /** A filmed frame's JPEG quality: text stays sharp, a frame of a page about a hundred kilobytes. */
    static final int FILM_QUALITY = 85;
    /** How the site's analysis moves about the page, and the writes it stops. */
    private final SiteExplorer explorer = new SiteExplorer();
    /**
     * What the page did that it does not show: the status it was served with, its dialogs, its scripts' errors, its own
     * site's failed requests.
     */
    private final ReactionWatcher reactions = new ReactionWatcher();

    /** Whether the browser has a window the user sees: launched visible, and not always out of sight. */
    private boolean windowed;
    /** "Let me show you": what the user does in the window, told as it comes. */
    private final ShowingRecorder recorder = new ShowingRecorder(owner, () -> page, work -> onOwner(() -> {
        work.run();
        return null;
    }));

    /** The elements the last snapshot listed; null before one. The owner thread's. */
    private JSHandle listed;

    private PlaywrightBrowser() {}

    /**
     * Which browser Build, demos and tests run in: Playwright's own Chromium, deployed with the project, or a Chrome or
     * Edge already installed on this computer — started with a profile of its own, without its extensions, and nothing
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
    public static Browsers launcher(PlaywrightInstallation installation, boolean alwaysHeadless) {
        return launcher(installation, alwaysHeadless, Channel.CHROMIUM);
    }

    /**
     * What opens a browser of that channel: a window when one is asked for, unless {@code alwaysHeadless}; and, for the
     * site map, a browser out of sight in which no service worker runs — a request a service worker made would escape
     * {@link #onlyRead}.
     */
    public static Browsers launcher(PlaywrightInstallation installation, boolean alwaysHeadless, Channel channel) {
        return new Browsers() {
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
                opened.reactions.watch(opened.page);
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
            runNumber = RunNumber.draw();
            page.navigate(url.toString());
            page.waitForLoadState();
            // what the site refused while the page opened says nothing of the login that follows
            reactions.takeTooManyRequests();
            return credentials.isEmpty() ? new Login(true, List.of(), Said.of("login.openedWithout"))
                    : LoginFormFiller.logIn(page, credentials);
        });
    }

    @Override
    public void openForLoginByHand(URI url, Credentials credentials) throws BrowserException {
        onOwner(() -> {
            this.credentials = credentials;
            runNumber = RunNumber.draw();
            page.navigate(url.toString());
            page.waitForLoadState();
            return null;
        });
    }

    @Override
    public List<Target> called(String role, String name) throws BrowserException {
        return onOwner(() -> {
            Settling.stableTree(page);
            return ElementLister.called(page, role, filled(name), this::locator);
        });
    }

    @Override
    public PageSnapshot snapshot() throws BrowserException {
        return onOwner(() -> {
            String tree = Settling.ariaTree(page);
            if (listed != null) listed.dispose();
            listed = ElementLister.list(page);
            return new PageSnapshot(page.url(), page.title(), tree, ElementLister.lines(listed));
        });
    }

    @Override
    public Target listed(int number) throws BrowserException {
        return onOwner(() -> {
            try {
                return listed == null ? null : ElementLister.target(listed, number, this::locator);
            } catch (PlaywrightException left) {
                return null;   // the page listed was left: its elements went with it
            }
        });
    }

    @Override
    public boolean asksForLogin() throws BrowserException {
        return onOwner(() -> page.locator(JUnitTestWriter.PASSWORD_FIELD).count() > 0);
    }

    @Override
    public TooManyRequests tooManyRequests(boolean onceSettled) throws BrowserException {
        return onOwner(() -> {
            if (onceSettled) {
                try {
                    Settling.ariaTree(page);
                    if (reactions.refusedARequest()) page.waitForTimeout(JUnitTestWriter.LOGIN_GONE_FOR_MS);
                } catch (PlaywrightException leaving) {
                    // a page that cannot be read as it goes: what was refused is known all the same
                }
            }
            return reactions.takeTooManyRequests();
        });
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
    public Browser.ElementKind kindOf(Target target) throws BrowserException {
        return onOwner(() -> ElementKindReader.kindOf(locator(target).first()));
    }

    @Override
    public BrowserStep pressed(BrowserStep step) throws BrowserException {
        return onOwner(() -> FoldedWords.pressed(StyledBox.pressed(step, this::locator, credentials), page, this::locator, credentials));
    }

    @Override
    public Browser.FieldLimits limits(Target target) throws BrowserException {
        return onOwner(() -> FieldReader.limits(locator(target).first()));
    }

    @Override
    public boolean holds(Target target, String value) throws BrowserException {
        return onOwner(() -> (Boolean) locator(target).first().evaluate(
                "(e, value) => e.tagName === 'SELECT' ? [...e.selectedOptions].some((o) => (o.label || o.text).trim() === value || o.value === value) : e.value === value",
                filled(value)));
    }

    @Override
    public Browser.PageReaction reaction() throws BrowserException {
        return onOwner(() -> reactions.read(page));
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

    /** The input types whose value is no text typed as it is: 2021-03-14 typed in a date field gives the year 10314. */
    private static final Set<String> NOT_TYPED = Set.of("date", "time", "month", "week", "datetime-local", "color", "range");

    @Override
    public void demonstrate(BrowserStep step) throws BrowserException {
        if (step.target() == null) {
            perform(step);
            return;
        }
        onOwner(() -> {
            String value = filled(step.value());
            Locator element = locator(step.target()).first();
            pointer.glideTo(page, element);
            switch (step.action()) {
                case CLICK, TICK, UNTICK -> pointer.ripple(page);
                default -> { }
            }
            if (step.action() == StepAction.FILL && !NOT_TYPED.contains(ElementKindReader.kindOf(element).type())) {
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
            String value = filled(step.value());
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
            // a check that does not hold fails the step, saying what was expected
            case EXPECT_VISIBLE -> expect(() -> PlaywrightAssertions.assertThat(element).isVisible(),
                    step.target().describe() + " is not visible");
            case EXPECT_TEXT -> expect(() -> PlaywrightAssertions.assertThat(element).containsText(value),
                    step.target().describe() + " does not contain \"" + step.value() + "\"");
            case EXPECT_VALUE -> expect(() -> PlaywrightAssertions.assertThat(element).hasValue(value),
                    step.target().describe() + " does not hold \"" + step.value() + "\"");
            case EXPECT_SELECTED -> expect(() -> PlaywrightAssertions.assertThat(element.locator("option:checked").first()).hasText(value),
                    "\"" + step.value() + "\" is not chosen in " + step.target().describe());
            case EXPECT_TITLE -> expect(() -> PlaywrightAssertions.assertThat(page).hasTitle(value), "the page's title is not \"" + step.value() + "\"");
            case EXPECT_TICKED -> expect(() -> PlaywrightAssertions.assertThat(element).isChecked(), step.target().describe() + " is not ticked");
            case EXPECT_UNTICKED -> expect(() -> PlaywrightAssertions.assertThat(element).not().isChecked(), step.target().describe() + " is ticked");
        }
        page.waitForLoadState();
    }

    @Override
    public boolean hasWindow() { return windowed; }

    @Override
    public void startShowing(Consumer<Shown> shown) throws BrowserException {
        recorder.start(shown);
    }

    @Override
    public void finishShowing() {
        recorder.finish();
    }

    @Override
    public void stopShowing() {
        recorder.stop();
    }

    @Override
    public void startFilming(Consumer<Frame> frames) throws BrowserException {
        onOwner(() -> {
            stopFilmingOnOwner();
            page.screencast().start(new Screencast.StartOptions().setQuality(FILM_QUALITY)
                    .setOnFrame(frame -> frames.accept(new Frame(frame.data(), Math.round(frame.timestamp())))));
            filmed = page;
            filmedTo = frames;
            return null;
        });
    }

    @Override
    public void stopFilming() {
        try {
            onOwner(() -> {
                stopFilmingOnOwner();
                return null;
            });
        } catch (BrowserException gone) {
            // the browser closed: its page films no more
        }
    }

    /**
     * The page filmed no longer: the one filming, even once another page is the browser's. Its last picture taken
     * first: what it painted since it was last asked something is never handed — the demo's end, its last step done.
     */
    private void stopFilmingOnOwner() {
        if (filmed == null) return;
        try {
            byte[] last = filmed.screenshot(new Page.ScreenshotOptions().setType(ScreenshotType.JPEG).setQuality(FILM_QUALITY));
            filmedTo.accept(new Frame(last, System.currentTimeMillis()));
        } catch (PlaywrightException closed) {
            // the page closed: the film ends with the last frame painted
        }
        try {
            filmed.screencast().stop();
        } catch (PlaywrightException closed) {
            // the page closed: nothing films it
        }
        filmed = null;
        filmedTo = null;
    }

    @Override
    public void close() {
        recorder.end();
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
        return onOwner(() -> explorer.visit(page, url));
    }

    @Override
    public PageOutline outline() throws BrowserException {
        return onOwner(() -> explorer.outline(page));
    }

    @Override
    public String follow(OutlineLink link) throws BrowserException {
        return onOwner(() -> explorer.follow(page, link));
    }

    @Override
    public String follow(OutlineWay way) throws BrowserException {
        return onOwner(() -> explorer.follow(page, way));
    }

    @Override
    public PageOutline expand(OutlineOpener opener) throws BrowserException {
        return onOwner(() -> explorer.expand(page, opener));
    }

    @Override
    public String address() throws BrowserException {
        return onOwner(() -> page.url());
    }

    @Override
    public void onlyRead() throws BrowserException {
        onOwner(() -> {
            explorer.onlyRead(page);
            return null;
        });
    }

    @Override
    public void onlyReadOnceOpened() throws BrowserException {
        onOwner(() -> {
            explorer.onlyReadOnceOpened(page);
            return null;
        });
    }

    @Override
    public void letWrite() {
        explorer.letWrite();
    }

    @Override
    public List<String> takeRefusedWrites() {
        return explorer.takeRefusedWrites();
    }

    @Override
    public PageOutline press(OutlineForm form, List<String> values, String button) throws BrowserException {
        return onOwner(() -> explorer.press(page, form, values, button));
    }

    /** Runs a Playwright assertion; when it does not hold, says so in the words given (the placeholders, never the login). */
    private static void expect(Runnable assertion, String otherwise) {
        try {
            assertion.run();
        } catch (AssertionError failed) {
            throw new IllegalStateException("The check does not hold: " + otherwise + ".");
        }
    }

    /** A failure in a sentence, for a person, not the call log under it ({@link FailureSummary#what}). */
    static String readable(Throwable failure) {
        return failure.getMessage() == null ? failure.getClass().getSimpleName() : FailureSummary.what(failure.getMessage());
    }

    /** For the tests: something done on the page as a person would, on the browser's thread — an Alt+click. */
    void onPage(Consumer<Page> act) throws BrowserException {
        onOwner(() -> {
            act.accept(page);
            return null;
        });
    }

    /** A step's text with its stand-ins filled: the login's, this run's number. */
    private String filled(String text) { return text == null ? null : credentials.fillIn(text).replace(BrowserStep.RUN, runNumber); }

    /** The target as JUnitTestWriter writes it in the test: exact names, its placeholders filled with the session's login. */
    Locator locator(Target target) {
        String text = filled(target.text());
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
            if (LOG.isLoggable(Level.FINE)) {
                StringWriter trace = new StringWriter();
                cause.printStackTrace(new PrintWriter(trace));
                LOG.fine(credentials.scrub(trace.toString()));
            }
            String message = readable(cause);
            throw new BrowserException((cause instanceof PlaywrightException ? "The browser: " : "") + message, cause);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new BrowserException("Interrupted while the browser was working.");
        } catch (RejectedExecutionException closed) {
            throw new BrowserException("The browser is closed: connect again.");
        }
    }
}
