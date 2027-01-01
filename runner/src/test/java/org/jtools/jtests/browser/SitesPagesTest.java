package org.jtools.jtests.browser;

/*-
 * #%L
 * JTests runner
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
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.TimeUnit;

import com.microsoft.playwright.Page;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.port.Browser;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * Reads the pages of the applications the new-sites trial runs on, for whoever writes its cases: logged in as JTests
 * logs in, each page's accessibility tree, HTML and picture. Only when asked: {@code -Djtests.sites.pages=<file>}, a line
 * {@code name<TAB>address<TAB>username<TAB>password<TAB>path path…} for each application; written beside that file.
 */
@EnabledIfSystemProperty(named = "jtests.sites.pages", matches = ".+")
class SitesPagesTest {

    static List<String> applications() throws Exception {
        return Files.readAllLines(Path.of(System.getProperty("jtests.sites.pages"))).stream().filter(line -> !line.isBlank() && !line.startsWith("#")).toList();
    }

    @ParameterizedTest
    @MethodSource("applications")
    void readsThePages(String line) throws Exception {
        String[] one = line.split("\t", -1);
        Path out = Files.createDirectories(Path.of(System.getProperty("jtests.sites.pages")).resolveSibling(one[0]));
        try (PlaywrightBrowser browser = (PlaywrightBrowser) PlaywrightBrowser.launcher(PlaywrightInstallation.find(), true).launch(false)) {
            Browser.Login login = browser.open(URI.create(one[1]), new Credentials(one[2], one[3]));
            TimeUnit.SECONDS.sleep(2);
            StringBuilder index = new StringBuilder("login: " + login.loggedIn() + " — " + login.message() + "\n");
            int number = 0;
            for (String path : one[4].split(" ")) {
                String name = String.format("%02d", ++number);
                browser.onPage(page -> {
                    page.navigate(URI.create(one[1]).resolve(path).toString());
                    page.waitForTimeout(2_500);
                    page.screenshot(new Page.ScreenshotOptions().setPath(out.resolve(name + ".png")));
                });
                Browser.PageSnapshot shown = browser.snapshot();
                index.append(name).append('\t').append(path).append('\t').append(shown.url()).append('\t').append(shown.title())
                        .append("\ttree ").append(shown.ariaTree().length()).append(", elements ").append(shown.elements().length()).append('\n');
                Files.writeString(out.resolve(name + ".tree.txt"), shown.ariaTree());
                Files.writeString(out.resolve(name + ".html"), browser.dom().asText());
            }
            Files.writeString(out.resolve("index.txt"), index);
        }
    }
}
