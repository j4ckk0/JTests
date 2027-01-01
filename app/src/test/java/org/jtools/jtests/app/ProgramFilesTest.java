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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import org.jtools.jtests.core.Platform;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.workbench.RunnableParts;
import org.jtools.jtests.runner.ConsoleRunner;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Where a ready-to-run suite's parts are found: beside a distribution's jar, or in a source build — and why none is
 * found for a JTests run from its classes, or a source build whose libraries' licences were not collected.
 */
class ProgramFilesTest {

    @BeforeEach
    void onAPlatformASuiteIsMadeFor() {
        assumeTrue(Platform.current().isPresent(), "a ready-to-run suite is made on Linux x64 or Windows x64");
    }

    private static Path touch(Path file) throws IOException {
        Files.createDirectories(file.getParent());
        return Files.writeString(file, file.getFileName().toString());
    }

    @Test
    void findsADistributionsPartsBesideItsJar(@TempDir Path folder) throws IOException {
        Path dist = folder.resolve("jtests-1.2.1");
        Path jar = touch(dist.resolve("jtests.jar")), node = touch(dist.resolve("node/node"));
        touch(dist.resolve("node/LICENSE"));
        touch(dist.resolve("licences/README.md"));
        RunnableParts parts = ProgramFiles.find(jar, dist.resolve("jre"), node);
        assertEquals(dist.resolve("jre"), parts.javaHome());
        assertEquals(dist.resolve("node/LICENSE"), parts.nodeLicence());
        assertEquals(jar, parts.programJar());
        assertEquals(ConsoleRunner.class.getName(), parts.mainClass());
        assertEquals(dist.resolve("LICENSE"), parts.licence());
        assertEquals(dist.resolve("NOTICE"), parts.notice());
        assertEquals(List.of(dist.resolve("licences")), parts.licenceFolders());
    }

    @Test
    void findsASourceBuildsPartsWhereTheBuildPutsThem(@TempDir Path folder) throws IOException {
        Path project = folder.resolve("JTests");
        Path jar = touch(project.resolve("app/target/jtests.jar")), node = touch(project.resolve("external/node/bin/node"));
        touch(project.resolve("external/node/LICENSE"));
        touch(project.resolve("app/src/licences/README.md"));
        JTestsException notBuilt = assertThrows(JTestsException.class, () -> ProgramFiles.find(jar, project.resolve("external/jdk"), node));
        assertTrue(notBuilt.getMessage().contains("app" + java.io.File.separator + "target" + java.io.File.separator + "dist" + java.io.File.separator
                + "licences") && notBuilt.getMessage().contains("build"), notBuilt.getMessage());

        touch(project.resolve("app/target/dist/licences/junit-jupiter-api/META-INF/LICENSE.md"));
        RunnableParts parts = ProgramFiles.find(jar, project.resolve("external/jdk"), node);
        assertEquals(project.resolve("external/node/LICENSE"), parts.nodeLicence(), "Node.js' own folder, above its bin/");
        assertEquals(project.resolve("LICENSE"), parts.licence());
        assertEquals(project.resolve("NOTICE"), parts.notice());
        assertEquals(List.of(project.resolve("app/target/dist/licences"), project.resolve("app/src/licences")), parts.licenceFolders());
    }

    @Test
    void refusesAJTestsRunFromItsClasses(@TempDir Path folder) throws IOException {
        Path node = touch(folder.resolve("external/node/bin/node"));
        JTestsException classes = assertThrows(JTestsException.class,
                () -> ProgramFiles.find(Files.createDirectories(folder.resolve("app/target/classes")), folder.resolve("jdk"), node));
        assertTrue(classes.getMessage().contains("runs from its classes"), classes.getMessage());
        Path elsewhere = touch(folder.resolve("somewhere/jtests.jar"));
        JTestsException noLicences = assertThrows(JTestsException.class, () -> ProgramFiles.find(elsewhere, folder.resolve("jdk"), node));
        assertTrue(noLicences.getMessage().contains("licences"), noLicences.getMessage());
    }
}
