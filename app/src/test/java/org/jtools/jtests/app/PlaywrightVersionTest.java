package org.jtools.jtests.app;

/*-
 * #%L
 * JTests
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

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * Playwright's version is said twice: the root pom's, the Java client's; externals.conf's, the driver setup unpacks
 * and the browsers it installs. A client drives only the driver of its own version.
 */
class PlaywrightVersionTest {

    @Test
    void theDriverSetupInstallsIsTheClientsVersion() throws Exception {
        Matcher version = Pattern.compile("<playwright.version>([^<]+)</playwright.version>").matcher(Files.readString(Path.of("pom.xml")));
        assertTrue(version.find(), "pom.xml: no <playwright.version>");
        String driver = "/driver/" + version.group(1) + "/driver-" + version.group(1) + ".jar";
        assertTrue(Files.readString(Path.of("externals.conf")).contains(driver), "externals.conf's PLAYWRIGHT_DRIVER names " + driver);
    }
}
