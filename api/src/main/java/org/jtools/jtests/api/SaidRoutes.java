package org.jtools.jtests.api;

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

import com.sun.net.httpserver.HttpHandler;

import org.jtools.framework.server.WebServer;
import org.jtools.jtests.core.JTestsException;

/**
 * Routes whose refusals of JTests' are said in the page's language: a 409 {@code {"error"}}, as Build's are. The
 * framework's own {@code refuse} mapping sends an exception's message, which is the English.
 */
final class SaidRoutes {

    private final WebServer server;

    private SaidRoutes(WebServer server) {
        this.server = server;
    }

    static SaidRoutes on(WebServer server) {
        return new SaidRoutes(server);
    }

    SaidRoutes get(String path, WebServer.Endpoint endpoint) {
        server.get(path, said(endpoint));
        return this;
    }

    SaidRoutes post(String path, WebServer.Endpoint endpoint) {
        server.post(path, said(endpoint));
        return this;
    }

    /** A plain handler, which answers its refusals itself. */
    SaidRoutes handle(String path, HttpHandler handler) {
        server.handle(path, handler);
        return this;
    }

    private static WebServer.Endpoint said(WebServer.Endpoint endpoint) {
        return ex -> {
            try {
                return endpoint.answer(ex);
            } catch (JTestsException refused) {
                throw new WebServer.Refusal(409, refused.said().in(ex.language()));
            }
        };
    }
}
