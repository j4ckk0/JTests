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

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * The Chrome and Edge installed on this computer, where Playwright itself looks for them when it is asked for its
 * {@code chrome} and {@code msedge} channels: what a distribution drives, which carries no browser of its own.
 */
public final class InstalledBrowsers {

    private static final String OS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT);

    private InstalledBrowsers() {}

    /** The channel to drive when none is asked: Chrome if it is installed, else Edge; empty if neither is. */
    public static Optional<PlaywrightBrowser.Channel> preferred() {
        if (installed(PlaywrightBrowser.Channel.CHROME)) return Optional.of(PlaywrightBrowser.Channel.CHROME);
        if (installed(PlaywrightBrowser.Channel.MSEDGE)) return Optional.of(PlaywrightBrowser.Channel.MSEDGE);
        return Optional.empty();
    }

    public static boolean installed(PlaywrightBrowser.Channel channel) {
        return places(channel).stream().anyMatch(Files::isExecutable);
    }

    /** Where Playwright looks for a channel's executable (its registry of browsers), on this system. */
    static List<Path> places(PlaywrightBrowser.Channel channel) {
        List<Path> places = new ArrayList<>();
        boolean chrome = channel == PlaywrightBrowser.Channel.CHROME;
        if (channel == PlaywrightBrowser.Channel.CHROMIUM) return places;
        if (OS.contains("windows")) {
            String relative = chrome ? "Google\\Chrome\\Application\\chrome.exe" : "Microsoft\\Edge\\Application\\msedge.exe";
            for (String root : new String[] {"LOCALAPPDATA", "PROGRAMFILES", "PROGRAMFILES(X86)"}) {
                String folder = System.getenv(root);
                if (folder != null) places.add(Path.of(folder, relative));
            }
        } else if (OS.contains("mac")) {
            places.add(Path.of(chrome ? "/Applications/Google Chrome.app/Contents/MacOS/Google Chrome"
                    : "/Applications/Microsoft Edge.app/Contents/MacOS/Microsoft Edge"));
        } else {
            places.add(Path.of(chrome ? "/opt/google/chrome/chrome" : "/opt/microsoft/msedge/msedge"));
        }
        return places;
    }
}
