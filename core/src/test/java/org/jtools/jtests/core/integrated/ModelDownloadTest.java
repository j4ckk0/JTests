package org.jtools.jtests.core.integrated;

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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import com.sun.net.httpserver.HttpServer;
import org.jtools.jtests.core.JTestsException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * A model downloaded as from its authors, from a server of the test's on this computer — never GitHub nor Hugging
 * Face —: its licence, llama.cpp's archive, the model behind a redirect, as Hugging Face serves it from its CDN.
 */
class ModelDownloadTest {

    private static final byte[] LICENCE = "Apache License 2.0, Tiny".getBytes(StandardCharsets.US_ASCII);

    @TempDir
    Path temp;
    private Path data;
    private IntegratedModels models;
    private HttpServer server;
    private String base;
    /** What the server serves, by path; the requests it had, in order. */
    private final Map<String, byte[]> served = new ConcurrentHashMap<>();
    private final List<String> asked = java.util.Collections.synchronizedList(new ArrayList<>());
    private LlamaCppRelease pinned;

    @BeforeEach
    void serve() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            asked.add(path);
            if (path.endsWith("/resolve/rev/" + TestPacks.MODEL_FILE)) {
                exchange.getResponseHeaders().add("Location", base + "/cdn/tiny");
                exchange.sendResponseHeaders(302, -1);
            } else if (served.containsKey(path)) {
                byte[] body = served.get(path);
                exchange.sendResponseHeaders(200, body.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(body);
                }
            } else {
                exchange.sendResponseHeaders(404, -1);
            }
            exchange.close();
        });
        server.start();
        base = "http://127.0.0.1:" + server.getAddress().getPort();
        data = temp.resolve("llm");
        models = new IntegratedModels(data, List.of());
        pinned = LlamaCppRelease.forThisPlatform().orElseThrow();
        served.put("/cdn/tiny", TestPacks.MODEL);
        served.put("/Qwen/Tiny/resolve/rev/LICENSE", LICENCE);
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    /** The model as the test's server serves it, its sums those given. */
    private void offers(String modelSum) {
        models.importer().downloadable = List.of(new ModelDownload.Downloadable("Tiny", TestPacks.MODEL_FILE, TestPacks.MODEL.length, modelSum,
                TestPacks.sha256(LICENCE), base + "/Qwen/Tiny", "rev", "Apache License 2.0"));
    }

    /** llama.cpp's archive for this platform, as the test's server serves it, the release's sum its own. */
    private void servesLlamaCpp() throws IOException {
        Map<String, Object> entries = new LinkedHashMap<>();
        entries.put(pinned.folder() + pinned.server(), "a server".getBytes(StandardCharsets.US_ASCII));
        Path archive = temp.resolve(pinned.archive());
        if (pinned.platform().equals("windows")) TestPacks.zip(entries, archive);
        else TestPacks.tarGz(entries, archive);
        byte[] bytes = Files.readAllBytes(archive);
        served.put("/llama/" + pinned.archive(), bytes);
        models.importer().releases = List.of(new LlamaCppRelease(pinned.build(), pinned.platform(), pinned.archive(), TestPacks.sha256(bytes),
                bytes.length, pinned.folder(), pinned.files(), pinned.licences()));
        models.importer().llamaCppSource = release -> base + "/llama/" + release.archive();
    }

    private ModelInstall.State downloading(String file) throws InterruptedException {
        assertEquals(ModelInstall.Status.RUNNING, models.startDownload(file).status());
        return TestPacks.ended(models);
    }

    @Test
    void downloadsLlamaCppAndTheModelWithItsLicenceThenTheModelAloneOnceLlamaCppIsThere() throws Exception {
        offers(TestPacks.sha256(TestPacks.MODEL));
        servesLlamaCpp();
        assertEquals(pinned.size() > 0 ? models.importer().releases.getFirst().size() : 0, models.llamaCppToDownload());
        ModelInstall.State state = downloading(TestPacks.MODEL_FILE);
        assertEquals(ModelInstall.Status.DONE, state.status(), state.message());
        assertEquals("Downloaded Tiny (Tiny-Q8_0.gguf) and llama.cpp b10896, with their licences, from their authors. Use it: it is listed under "
                + "The integrated model.", state.message());
        assertEquals(ModelInstall.Kind.DOWNLOAD, state.kind());
        assertTrue(java.util.Arrays.equals(TestPacks.MODEL, Files.readAllBytes(data.resolve("models/" + TestPacks.MODEL_FILE))));
        assertEquals("Apache License 2.0, Tiny", Files.readString(data.resolve("models/Tiny-Q8_0-LICENSE")));
        assertTrue(models.runnable());
        assertEquals(data.resolve("models/Tiny-Q8_0-LICENSE"), models.resolve(TestPacks.MODEL_FILE).licence());
        assertFalse(Files.exists(data.resolve(ModelInstall.DOWNLOADING)), "the download's folder goes");
        assertEquals(List.of("/Qwen/Tiny/resolve/rev/LICENSE", "/llama/" + pinned.archive(), "/Qwen/Tiny/resolve/rev/" + TestPacks.MODEL_FILE, "/cdn/tiny"),
                asked, "the redirect followed, as Hugging Face's to its CDN");

        assertEquals(0, models.llamaCppToDownload(), "llama.cpp's build is there now");
        asked.clear();
        assertEquals(ModelInstall.Status.DONE, downloading(TestPacks.MODEL_FILE).status());
        assertFalse(asked.contains("/llama/" + pinned.archive()), "llama.cpp is not downloaded again: " + asked);
    }

    @Test
    void refusesAModelWhoseSumIsNotTheOneJTestsWasTriedWithAndKeepsNothingOfIt() throws Exception {
        offers("0".repeat(64));
        servesLlamaCpp();
        ModelInstall.State state = downloading(TestPacks.MODEL_FILE);
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertEquals(TestPacks.MODEL_FILE + ", as 127.0.0.1 serves it now, is not the file JTests was tried with: its SHA-256 differs. JTests takes no other.",
                state.message());
        assertFalse(Files.exists(data.resolve("models/" + TestPacks.MODEL_FILE)));
        assertFalse(Files.exists(data.resolve(ModelInstall.DOWNLOADING)));
    }

    @Test
    void saysWhatTheServerAnsweredWhenAFileIsNotThere() throws Exception {
        offers(TestPacks.sha256(TestPacks.MODEL));
        servesLlamaCpp();
        served.remove("/Qwen/Tiny/resolve/rev/LICENSE");
        ModelInstall.State state = downloading(TestPacks.MODEL_FILE);
        assertEquals(ModelInstall.Status.FAILED, state.status());
        assertEquals("127.0.0.1 answered 404 for LICENSE: try again later.", state.message());
        assertFalse(Files.exists(data.resolve(pinned.server())), "nothing installed before the licence came");
    }

    @Test
    void stopsOnCancelKeepingNoModel() throws Exception {
        offers(TestPacks.sha256(TestPacks.MODEL));
        servesLlamaCpp();
        CountDownLatch held = new CountDownLatch(1), release = new CountDownLatch(1);
        models.importer().afterChunk = () -> {
            if (models.importState().step().startsWith("Downloading " + TestPacks.MODEL_FILE)) {
                held.countDown();
                try {
                    release.await(10, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        };
        models.startDownload(TestPacks.MODEL_FILE);
        assertTrue(held.await(10, TimeUnit.SECONDS));
        models.cancelImport();
        release.countDown();
        ModelInstall.State state = TestPacks.ended(models);
        assertEquals(ModelInstall.Status.CANCELLED, state.status());
        assertEquals("Download cancelled: llama.cpp is installed, the model was not kept.", state.message());
        assertFalse(Files.exists(data.resolve("models/" + TestPacks.MODEL_FILE)));
        assertFalse(Files.exists(data.resolve(ModelInstall.DOWNLOADING)));
    }

    @Test
    void refusesAModelItDoesNotOfferAndAnAddressThatIsNotHttps() throws Exception {
        offers(TestPacks.sha256(TestPacks.MODEL));
        JTestsException other = assertThrows(JTestsException.class, () -> models.startDownload("Other.gguf"));
        assertEquals("JTests downloads Tiny-Q8_0.gguf only.", other.getMessage());
        JTestsException plain = assertThrows(JTestsException.class, () -> new ModelDownload(models.importer())
                .fetch("http://models.example/tiny.gguf", temp.resolve("tiny.gguf"), "0".repeat(64), "Downloading", 0));
        assertEquals("JTests downloads over HTTPS only, and http://models.example/tiny.gguf is not.", plain.getMessage());
    }

    /** The model JTests downloads is the one externals.conf names for the build, at the revision pinned. */
    @Test
    void offersTheModelExternalsConfNames() throws Exception {
        Path root = Path.of(System.getProperty("basedir", "core"), "..").toAbsolutePath().normalize();
        Map<String, String> externals = ModelPackBuild.externals(root.resolve("externals.conf"));
        ModelDownload.Downloadable qwen = ModelDownload.MODELS.getFirst();
        assertEquals(externals.get("MODEL"), qwen.url());
        assertEquals(externals.get("MODEL_SHA256"), qwen.sha256());
        assertEquals(externals.get("MODEL_LICENSE"), qwen.licenceUrl());
        assertTrue(qwen.url().startsWith("https://huggingface.co/Qwen/Qwen3-1.7B-GGUF/resolve/" + qwen.revision() + "/"));
        Path licence = root.resolve("external/dist/model-LICENSE");
        if (Files.isRegularFile(licence)) assertEquals(TestPacks.sha256(Files.readAllBytes(licence)), qwen.licenceSha256());
    }
}
