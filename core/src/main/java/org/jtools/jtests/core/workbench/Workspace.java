package org.jtools.jtests.core.workbench;

/*-
 * #%L
 * JTests core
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

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.jtools.framework.support.Json;
import org.jtools.jtests.core.JTestsException;

/**
 * The user's tests on disk, one folder: the sites ({@code sites.json}), and for each site its Java classes — tests and
 * suites, what is compiled and run — ({@code sites/<id>/java/}), what JTests knows of each test and suite
 * ({@code tests/}, {@code suites/}) and its runs ({@code runs/}). A test's {@code .java} is the test: what is shown and
 * what runs, edited by hand if the user wishes. No credential is ever written here. Every name that becomes a path is
 * checked first: a site's id, a class name, a run's id.
 */
public final class Workspace {

    private static final Pattern SITE_ID = Pattern.compile("[a-z0-9][a-z0-9-]{0,39}");
    private static final Pattern CLASS_NAME = org.jtools.jtests.core.script.JavaNames.CLASS_NAME;
    private static final Pattern RUN_ID = Pattern.compile("[0-9]{8}-[0-9]{6}-[a-z0-9]{4}");
    private static final String JAVA = ".java", JSON = ".json";

    private final Path root;

    public Workspace(Path root) {
        this.root = root.toAbsolutePath();
    }

    public Path root() { return root; }

    // the sites

    public List<Site> sites() {
        Path file = root.resolve("sites.json");
        if (!Files.exists(file)) return List.of();
        List<Site> sites = new ArrayList<>();
        if (Json.parse(read(file)) instanceof List<?> list) {
            for (Object item : list) {
                if (item instanceof Map<?, ?> site && site.get("id") instanceof String id && SITE_ID.matcher(id).matches()) {
                    sites.add(new Site(id, String.valueOf(site.get("name")), String.valueOf(site.get("url"))));
                }
            }
        }
        return sites;
    }

    public void saveSites(List<Site> sites) {
        write(root.resolve("sites.json"), Json.write(sites.stream().map(site -> {
            Map<String, Object> json = Json.obj();
            json.put("id", site.id());
            json.put("name", site.name());
            json.put("url", site.url());
            return json;
        }).toList()));
    }

    /** The folder of a site's Java classes, its tests' and suites'. */
    public Path javaFolder(String siteId) { return site(siteId).resolve("java"); }

    /** The folder a run, or a save's compile check, compiles into; removed once it is done. */
    public Path buildFolder(String siteId, String runId) { return site(siteId).resolve("build").resolve(checked(RUN_ID, runId, "run")); }

    /** Every class of the site's Java folder, by name. */
    public List<String> javaClasses(String siteId) {
        Path folder = javaFolder(siteId);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JAVA))
                    .map(name -> name.substring(0, name.length() - JAVA.length()))
                    .filter(name -> CLASS_NAME.matcher(name).matches()).sorted().toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    public boolean hasClass(String siteId, String className) {
        return Files.exists(javaFile(siteId, className));
    }

    public String source(String siteId, String className) {
        Path file = javaFile(siteId, className);
        if (!Files.exists(file)) throw new JTestsException("No class " + className + " in this site's tests.");
        return read(file);
    }

    public void writeSource(String siteId, String className, String source) { write(javaFile(siteId, className), source); }

    public void deleteClass(String siteId, String className) { delete(javaFile(siteId, className)); }

    // what JTests knows of the tests and suites, and the runs: JSON objects

    public Map<?, ?> info(String siteId, String kind, String name) {
        Path file = infoFile(siteId, kind, name);
        return Files.exists(file) && Json.parse(read(file)) instanceof Map<?, ?> map ? map : Map.of();
    }

    public void writeInfo(String siteId, String kind, String name, Map<String, Object> info) { write(infoFile(siteId, kind, name), Json.write(info)); }

    public void deleteInfo(String siteId, String kind, String name) { delete(infoFile(siteId, kind, name)); }

    /** The names the site has information of, of a kind: its suites. */
    public List<String> infoNames(String siteId, String kind) {
        Path folder = site(siteId).resolve(kind);
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.map(file -> file.getFileName().toString()).filter(name -> name.endsWith(JSON))
                    .map(name -> name.substring(0, name.length() - JSON.length()))
                    .filter(name -> CLASS_NAME.matcher(name).matches()).sorted().toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    public void writeRun(String siteId, String runId, Map<String, Object> run) {
        write(site(siteId).resolve("runs").resolve(checked(RUN_ID, runId, "run") + JSON), Json.write(run));
    }

    /** The site's runs, the newest first, at most {@code limit}. */
    public List<Map<?, ?>> runs(String siteId, int limit) {
        Path folder = site(siteId).resolve("runs");
        if (!Files.isDirectory(folder)) return List.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(file -> file.getFileName().toString().endsWith(JSON))
                    .sorted(Comparator.comparing((Path file) -> file.getFileName().toString()).reversed()).limit(limit)
                    .map(file -> Json.parse(read(file))).filter(Map.class::isInstance).<Map<?, ?>>map(Map.class::cast).toList();
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    /** Whether a run's id is one this workspace makes: it names a file. */
    public static boolean isRunId(String id) { return id != null && RUN_ID.matcher(id).matches(); }

    /** Removes a site's folder — its runs and builds — once it is out of the list. */
    public void deleteSiteFolder(String siteId) { deleteTree(site(siteId)); }

    /** Removes a folder and what it holds: a run's build. */
    public static void deleteTree(Path folder) {
        if (!Files.exists(folder)) return;
        try (Stream<Path> paths = Files.walk(folder)) {
            paths.sorted(Comparator.reverseOrder()).forEach(Workspace::delete);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private Path site(String siteId) { return root.resolve("sites").resolve(checked(SITE_ID, siteId, "site")); }

    private Path javaFile(String siteId, String className) {
        return javaFolder(siteId).resolve(checked(CLASS_NAME, className, "class") + JAVA);
    }

    private Path infoFile(String siteId, String kind, String name) {
        if (!kind.equals("tests") && !kind.equals("suites")) throw new IllegalArgumentException(kind);
        return site(siteId).resolve(kind).resolve(checked(CLASS_NAME, name, "class") + JSON);
    }

    private static String checked(Pattern pattern, String name, String what) {
        if (name == null || !pattern.matcher(name).matches()) throw new JTestsException("\"" + name + "\" is not a " + what + " name.");
        return name;
    }

    private static String read(Path file) {
        try {
            return Files.readString(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private static void write(Path file, String text) {
        try {
            Files.createDirectories(file.getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            Files.writeString(temporary, text);
            Files.move(temporary, file, java.nio.file.StandardCopyOption.REPLACE_EXISTING, java.nio.file.StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }

    private static void delete(Path file) {
        try {
            Files.deleteIfExists(file);
        } catch (IOException failed) {
            throw new UncheckedIOException(failed);
        }
    }
}
