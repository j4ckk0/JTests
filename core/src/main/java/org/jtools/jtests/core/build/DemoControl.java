package org.jtools.jtests.core.build;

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

import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.Said;
import org.jtools.jtests.core.movie.Ffmpeg;
import org.jtools.jtests.core.movie.MovieFormat;
import org.jtools.jtests.core.plan.TestPlan;
import org.jtools.jtests.core.port.Browser.BrowserException;
import org.jtools.jtests.core.step.BrowserStep;

/**
 * The demo of the session's test, in a browser window: begun at its first step, then each step done at Next, or all
 * played one after another ({@link DemoPlayer}), paused, stopped; its window brought in front of the others as it
 * goes, for the person to watch it. It shares {@link BuildSession}'s lock — its controls take it, its other methods
 * are called under it — and speaks through the session: the message the session's state shows, then that state
 * published, both under the lock.
 */
final class DemoControl {

    private static final Logger LOG = Logger.getLogger(DemoControl.class.getName());

    private final Object lock;
    private final SiteConnection site;
    private final Consumer<Said> message;
    private final Supplier<BuildState> publish;
    private final Demo demo = new Demo();
    private final DemoPlayer player;
    private final DemoFilming movie;

    /**
     * The demo of a session whose lock is {@code lock}, on its site: {@code message} sets the message its state shows,
     * {@code publish} publishes that state. Kept apart, so that a play that ends is published once it has stopped.
     */
    DemoControl(Object lock, SiteConnection site, Consumer<Said> message, Supplier<BuildState> publish) {
        this.lock = lock;
        this.site = site;
        this.message = message;
        this.publish = publish;
        this.player = new DemoPlayer(lock);
        this.movie = new DemoFilming(lock, publish, Clock.systemDefaultZone());
    }

    /**
     * The demo of {@code plan} begun, under the session's lock: the demo under way ended, the site opened anew in a
     * window, its first step highlighted, the window brought to the front. A failure leaves the site half open: the
     * session forgets it.
     */
    void start(String siteId, TestPlan plan, Credentials siteLogin) throws BrowserException {
        end();
        message.accept(demo.open(site, siteId, plan, siteLogin));
        windowToFront();
        LOG.info(() -> "demo of " + plan.className() + " started");
    }

    /**
     * The demo just begun filmed, for a movie in {@code format} written into {@code folder} — by {@code ffmpeg}
     * unless a GIF — once it ends: over, stopped, or another begun.
     */
    void film(MovieFormat format, Optional<Ffmpeg> ffmpeg, Path folder) throws BrowserException {
        movie.start(site.browser(), demo.testName(), format, ffmpeg, folder);
    }

    /** The demo's movie as the page shows it; null when there is none. */
    BuildState.MovieState movie() { return movie.state(); }

    /** The movie's line put away, once written or not. */
    void forgetMovie() { movie.forget(); }

    /** The movie's line put away when it is that file's: the file was deleted. */
    void forgetMovie(String fileName) { movie.forget(fileName); }

    /** The program's end, without the lock: a film under way dropped, a movie being written given up to 10 s. */
    void closeMovie() { movie.close(); }

    /**
     * Does the step shown and checks its expected result, then shows the next one; a step that cannot be done, or an
     * expected result that does not hold, ends the demo there, and says why. A login the site takes not for now is
     * played again by itself once the site was left alone as long as it asks: Pause and Stop end that wait.
     */
    BuildState next() {
        synchronized (lock) {
            if (!demo.isOn() || demo.isOver()) throw new JTestsException(Said.of("demo.noStep"));
            player.stop();
            windowToFront();
            message.accept(demo.next(site));
            if (demo.isOver()) movie.finish();
            if (demo.isWaiting()) player.play(demo.waitLeft(), () -> playStep(null), publish::get);
            return publish.get();
        }
    }

    /**
     * Plays the demo's steps one after another to its end, each highlighted for {@code pause} before it is done and
     * its expected result checked; a step that cannot be done, or an expected result that does not hold, ends it there.
     */
    BuildState play(Duration pause) {
        if (pause.isNegative() || pause.compareTo(BuildSession.MAX_PLAY_PAUSE) > 0) {
            throw new JTestsException(Said.of("demo.pauseRange", BuildSession.MAX_PLAY_PAUSE.toSeconds()));
        }
        synchronized (lock) {
            if (!demo.isOn() || demo.isOver()) throw new JTestsException(Said.of("demo.noStep"));
            site.requireLoggedIn();
            windowToFront();
            if (!player.isPlaying()) player.play(longer(pause, demo.waitLeft()), () -> playStep(pause), publish::get);
            return publish.get();
        }
    }

    /** Pauses a demo being played: the step highlighted stays, for Next or for Play all again. */
    BuildState pause() {
        synchronized (lock) {
            player.stop();
            return publish.get();
        }
    }

    /** Ends the demo; the browser stays where it is. */
    BuildState stop() {
        synchronized (lock) {
            end();
            site.clearHighlightQuietly();
            message.accept(Said.NOTHING);
            return publish.get();
        }
    }

    /** The demo ended, and its play with it: under the session's lock, as another of its operations begins. */
    void end() {
        player.stop();
        movie.finish();
        demo.stop();
    }

    /** What the page shows of the demo, under the session's lock; null when there is none. */
    BuildState.DemoState state() { return demo.state(player.isPlaying()); }

    /** Whether a demo is under way, over or not. */
    boolean isOn() { return demo.isOn(); }

    /** The action highlighted in the browser now, drawn again once a screenshot is taken; null once over. */
    BrowserStep highlighted() { return demo.highlighted(); }

    /** The number of the step highlighted now; 0 once over. */
    int highlightedNumber() { return demo.isOver() ? 0 : demo.currentNumber(); }

    private static Duration longer(Duration one, Duration other) { return one.compareTo(other) > 0 ? one : other; }

    /**
     * A step of the demo played, under the lock: how long to wait before the next — {@code pause}, or what the site asks
     * before its login is tried again —, null when there is none to play.
     */
    private Duration playStep(Duration pause) {
        try {
            message.accept(demo.next(site));
        } catch (JTestsException failure) {
            message.accept(failure.said());
            movie.finish();
            return null;
        }
        if (demo.isOver()) {
            movie.finish();
            return null;
        }
        if (!demo.isWaiting() && pause == null) return null;
        publish.get();
        return demo.isWaiting() ? demo.waitLeft() : pause;
    }

    /** The demo's window brought in front of the others, for the person to watch it; a window that cannot come says nothing. */
    private void windowToFront() {
        try {
            if (site.isOpen()) site.browser().bringToFront();
        } catch (BrowserException ignored) {
            // the desktop keeps the window where it is: the demo plays all the same
        }
    }
}
