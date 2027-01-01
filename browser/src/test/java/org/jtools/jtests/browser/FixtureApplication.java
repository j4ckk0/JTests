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

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * A small web application to guide through in the tests: a login form, a home page that greets the user by name and
 * has a search box, an orders page with a form — so that a guide logs in, crosses pages, fills and saves —, and links
 * a site map must follow (one by a script) or leave alone (the log-out, one that posts). The login form and the orders
 * form are drawn by a script after the page has loaded, as a single-page application draws them. Its help page has a
 * menu whose link a script draws when it is opened, two routes of the page ({@code #/faq}), and a button to a contact
 * page that no link leads to, with a form. Behind the reports' New report, a form whose buttons show a sub-form — whose
 * own shows another —, send a preview with a script, and lead to the templates; and a draft's form that its Continue
 * sends: what the site map presses, and stops.
 * This computer only: on port 0 in the tests; on its own, to try JTests on ({@link #main}, scripts/linux/fixture.local.sh).
 */
public final class FixtureApplication implements AutoCloseable {

    public static final String USERNAME = "alice.tester", PASSWORD = "s3cret-Pa55";
    /** The port it serves when started on its own. */
    public static final int DEFAULT_PORT = 18080;
    private static final String SESSION = "session=ok";
    /** The transfer page's daily limit: below what its Amount field allows, as a bank's may be. */
    static final int DAILY_LIMIT = 1000;
    /** The transfers sent: each one's page numbered after the last, from 57. */
    private final java.util.concurrent.atomic.AtomicInteger transfers = new java.util.concurrent.atomic.AtomicInteger(56);

    private final HttpServer server;
    /** Every request it answered, "METHOD /path", in order: what a test checks it was, or was not, asked. */
    /** A page's counters: one of its own site not there, one of another site that does not answer. */
    private static final String COUNTERS = "<img alt=\"\" src=\"/counter.gif\"><img alt=\"\" src=\"http://127.0.0.2:9/pixel.gif\">";

    public final java.util.List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();

    /** On a free port, for a test. */
    public FixtureApplication() throws IOException {
        this(0);
    }

    public FixtureApplication(int port) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 0);
        server.createContext("/", this::answer);
        server.start();
    }

    /** Serves the application on its own until stopped: {@code [--port N]}, {@value #DEFAULT_PORT} by default. */
    public static void main(String[] args) throws Exception {
        if (args.length != 0 && !(args.length == 2 && args[0].equals("--port") && args[1].matches("[0-9]{1,5}"))) {
            System.err.println("Usage: FixtureApplication [--port N]");
            System.exit(2);
        }
        int port = args.length == 2 ? Integer.parseInt(args[1]) : DEFAULT_PORT;
        FixtureApplication application = new FixtureApplication(port);
        Runtime.getRuntime().addShutdownHook(new Thread(application::close));
        System.out.println("The fixture shop is on " + application.url("/"));
        System.out.println("Its login: " + USERNAME + " / " + PASSWORD + " (a test login, nothing else)");
        System.out.println("Ctrl+C to stop.");
        Thread.currentThread().join();
    }

    public URI url(String path) { return URI.create("http://127.0.0.1:" + server.getAddress().getPort() + path); }

    @Override
    public void close() { server.stop(0); }

    private void answer(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        requests.add(exchange.getRequestMethod() + " " + path);
        boolean loggedIn = SESSION.equals(exchange.getRequestHeaders().getFirst("Cookie"));
        if (path.equals("/login") && exchange.getRequestMethod().equals("POST")) {
            Map<String, String> form = form(exchange);
            if (USERNAME.equals(form.get("username")) && PASSWORD.equals(form.get("password"))) {
                exchange.getResponseHeaders().add("Set-Cookie", SESSION + "; Path=/");
                redirect(exchange, "/home");
            } else {
                page(exchange, "Login", loginForm("Wrong login or password."));
            }
        } else if (path.equals("/floor")) {
            // a page whose one link leads to an error, beside a way out a random walk never takes
            // on every page, a counter of its own that is not there and another site's that does not answer: the site's
            // errors whichever way it is used, and another's, neither a walk's finding
            page(exchange, "Floor", "<h1>Floor</h1><a href=\"/helpdesk\">Help desk</a> <a href=\"/logout\">Log out</a>" + COUNTERS);
        } else if (path.equals("/helpdesk")) {
            page(exchange, 500, "Error", "<h1>Something went wrong</h1>" + COUNTERS);
        } else if (path.equals("/bank")) {
            // the bank's home, open without a login: its links lead to a transfer, and to bills
            page(exchange, "Bank", "<h1>Your bank</h1><a href=\"/transfer\">New transfer</a> <a href=\"/bills\">Pay a bill</a>");
        } else if (path.equals("/bills")) {
            // a page that works only when its link is followed: opened by its address, it refuses — a way that does not work
            String from = exchange.getRequestHeaders().getFirst("Referer");
            if (from != null && from.endsWith("/bank")) page(exchange, "Bills", "<h1>Bills</h1>");
            else page(exchange, 403, "Refused", "<h1>Refused</h1><p role=\"alert\">Open this page from your bank's home.</p>");
        } else if (path.equals("/transfer") && exchange.getRequestMethod().equals("POST")) {
            // the bank takes what the field allows up to its daily limit only, and says so once its script has drawn
            // the page: what a variant of the test finds out
            Map<String, String> form = form(exchange);
            double amount = Double.parseDouble(form.getOrDefault("amount", "0"));
            if (amount > DAILY_LIMIT) {
                page(exchange, 422, "Transfer", "<h1>New transfer</h1>" + drawnLater("<p role=\"alert\">Above your daily limit of " + DAILY_LIMIT + ".</p>"));
            } else {
                // each transfer a page of its own, its number another every time, its reference said back
                redirect(exchange, "/transfer/sent/" + transfers.incrementAndGet() + "?ref="
                        + java.net.URLEncoder.encode(form.getOrDefault("reference", ""), StandardCharsets.UTF_8));
            }
        } else if (path.startsWith("/transfer/sent/")) {
            String number = path.substring("/transfer/sent/".length());
            String query = exchange.getRequestURI().getRawQuery();
            String reference = query != null && query.startsWith("ref=") ? URLDecoder.decode(query.substring(4), StandardCharsets.UTF_8) : "";
            // its receipt, fetched by its script: the bank's API fails on a reference that is not plain ASCII
            page(exchange, "Transfer " + number, "<h1>Transfer sent</h1><h2>Reference: " + escape(reference) + "</h2><p role=\"status\">Transfer #" + number
                    + " is on its way.</p><script>fetch('/api/receipt?ref=' + encodeURIComponent(" + jsString(reference) + "));</script>");
        } else if (path.equals("/api/receipt")) {
            String query = exchange.getRequestURI().getRawQuery();
            String reference = query != null && query.startsWith("ref=") ? URLDecoder.decode(query.substring(4), StandardCharsets.UTF_8) : "";
            byte[] answer = "{}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(reference.chars().allMatch(c -> c < 128) ? 200 : 500, answer.length);
            exchange.getResponseBody().write(answer);
            exchange.close();
        } else if (path.equals("/transfer")) {
            // open without a login and linked from nowhere, as /showing: fields that say what they accept, for the limit values of a test's variants
            page(exchange, "Transfer", """
                    <h1>New transfer</h1>
                    <form method="post" action="/transfer">
                      <label for="payee">Payee</label> <select id="payee" name="payee"><option>Flat 4B rent</option><option>Water</option><option>Gas</option></select>
                      <label for="amount">Amount</label> <input id="amount" name="amount" type="number" min="1" max="5000" step="0.01" required>
                      <label for="reference">Reference</label> <input id="reference" name="reference" minlength="2" maxlength="18" required>
                      <label for="postcode">Postcode</label> <input id="postcode" name="postcode" pattern="[0-9]{5}">
                      <label for="card">Card</label> <input id="card" autocomplete="cc-number">
                      <button type="submit">Continue</button>
                      <button type="button" onclick="console.error('Transfer cancelled'); if (confirm('Cancel this transfer?')) location = '/transfer'">Cancel</button>
                    </form>""");
        } else if (path.equals("/showing")) {
            // linked from nowhere, so that the site map never sees it, and open without a login: what "Let me show you" records
            page(exchange, "Showing", """
                    <h1>Showing</h1>
                    <label for="city">City</label> <input id="city" name="city">
                    <label for="secret">Secret</label> <input id="secret" type="password">
                    <label><input type="checkbox" id="news"> Send me news</label>
                    <label for="size">Size</label> <select id="size"><option>Small</option><option>Large</option></select>
                    <p id="total">Total: 12 euros</p>
                    <button type="button" onclick="document.getElementById('total').textContent = 'Saved'">Save</button>
                    <label for="code">Code</label> <input id="code" autocomplete="one-time-code">
                    <div contenteditable="true" id="note">Dear Bob</div>
                    <a href="/showing?again">Next page</a>
                    <a href="http://localhost:%d/showing?elsewhere">Elsewhere</a>""".formatted(exchange.getLocalAddress().getPort()));
        } else if (!loggedIn) {
            page(exchange, "Login", loginForm(""));
        } else if (path.equals("/orders") && exchange.getRequestMethod().equals("POST")) {
            page(exchange, "Orders", "<h1>Orders</h1><p role=\"status\">Order saved: " + escape(form(exchange).get("product")) + "</p>");
        } else if (path.equals("/orders")) {
            page(exchange, "Orders", "<h1>Orders</h1>" + drawnLater("""
                    <form method="post" action="/orders">
                      <label for="product">Product</label> <input id="product" name="product">
                      <button type="submit">Save</button>
                    </form>"""));
        } else if (path.equals("/settings")) {
            page(exchange, "Settings", "<h1>Settings</h1><form method=\"post\" action=\"/settings\"><button type=\"submit\">Save</button></form>");
        } else if (path.equals("/logout")) {
            page(exchange, "Logged out", "<h1>Logged out</h1>");
        } else if (path.equals("/profile")) {
            page(exchange, "Profile", "<h1>Profile</h1><p>" + USERNAME + "</p>");
        } else if (path.equals("/help")) {
            page(exchange, "Help", """
                    <h1>Help</h1>
                    <button type="button" id="menu-button" aria-expanded="false" onclick="openMenu()">Menu</button><div id="menu"></div>
                    <nav><a href="#/faq">FAQ</a> <a href="#/hours">Opening hours</a></nav><div id="route"></div>
                    <button type="button" onclick="location.href = '/contact'">Contact us</button>
                    <script>
                      function openMenu() {
                        document.getElementById('menu').innerHTML = '<a href="#" onclick="location.href = \\'/reports\\'; return false;">Reports</a>';
                        document.getElementById('menu-button').setAttribute('aria-expanded', 'true');
                      }
                      function route() {
                        const titles = { '#/faq': 'Questions', '#/hours': 'Opening hours' };
                        document.getElementById('route').innerHTML = titles[location.hash] ? '<h2>' + titles[location.hash] + '</h2>' : '';
                      }
                      window.addEventListener('hashchange', route);
                      route();
                    </script>""");
        } else if (path.equals("/reports")) {
            page(exchange, "Reports", "<h1>Reports</h1><a href=\"/reports/new\">New report</a>");
        } else if (path.equals("/reports/new")) {
            page(exchange, "New report", """
                    <h1>New report</h1>
                    <form method="post" action="/reports" aria-label="Report">
                      <label for="title">Title</label> <input id="title" name="title" required>
                      <label for="period">Period</label>
                      <select id="period" name="period" required><option value="">Choose</option><option value="week">Week</option></select>
                      <button type="button" onclick="addSection()">Add a section</button>
                      <button type="button" onclick="fetch('/reports/preview', {method: 'POST', body: document.getElementById('title').value})">Preview</button>
                      <button type="button" onclick="location.href = '/reports/templates'">Choose a template</button>
                      <button type="submit">Publish</button>
                    </form>
                    <div id="sections"></div>
                    <form method="post" action="/reports/drafts" aria-label="Draft">
                      <label for="note">Note</label> <input id="note" name="note"> <button type="submit">Continue</button>
                    </form>
                    <script>
                      function addSection() {
                        document.getElementById('sections').innerHTML = '<form method="post" action="/reports/sections" aria-label="Section">'
                          + '<label for="heading">Heading</label> <input id="heading" name="heading" required>'
                          + '<button type="button" onclick="addChart()">Add a chart</button> <button type="submit">Save the section</button>'
                          + '</form><div id="charts"></div>';
                      }
                      function addChart() {
                        document.getElementById('charts').innerHTML = '<form aria-label="Chart"><label for="kind">Kind</label>'
                          + ' <select id="kind"><option value="bar">Bar</option></select> <button type="submit">Save the chart</button></form>';
                      }
                    </script>""");
        } else if (path.equals("/reports/templates")) {
            page(exchange, "Templates", "<h1>Templates</h1><p>Weekly</p>");
        } else if (path.equals("/contact")) {
            page(exchange, "Contact", """
                    <h1>Contact</h1>
                    <form method="post" action="/contact" aria-label="Write to us">
                      <label for="email">Email</label> <input id="email" name="email" type="email" required>
                      <label for="message">Message</label> <textarea id="message" name="message"></textarea>
                      <button type="submit">Send</button>
                    </form>""");
        } else {
            page(exchange, "Home", "<h1>Welcome, " + USERNAME + "</h1><input type=\"text\" name=\"q\" placeholder=\"Search\">"
                    + "<nav><a href=\"/orders\">Orders</a> <a href=\"/help\">Help</a> <a href=\"/profile\">Profile of " + USERNAME + "</a>"
                    + " <a href=\"#\" onclick=\"location.href = '/settings'; return false;\">Settings</a> <a href=\"/logout\">Log out</a>"
                    + " <a href=\"#\" onclick=\"fetch('/favourites', {method: 'POST'}); return false;\">Add to favourites</a></nav>");
        }
    }

    private static String loginForm(String error) {
        return "<h1>Sign in</h1>" + (error.isEmpty() ? "" : "<p role=\"alert\">" + error + "</p>") + drawnLater("""
                <form method="post" action="/login">
                  <label for="username">Username</label> <input id="username" name="username" autocomplete="username">
                  <label for="password">Password</label> <input id="password" name="password" type="password">
                  <button type="submit">Sign in</button>
                </form>""");
    }

    /** HTML a script draws 400 ms after the page has loaded. */
    private static String drawnLater(String html) {
        String quoted = html.replace("\\", "\\\\").replace("`", "\\`").replace("$", "\\$");
        return "<div id=\"later\"></div><script>window.addEventListener('load', () => setTimeout(() => {"
                + "document.getElementById('later').innerHTML = `" + quoted + "`; }, 400));</script>";
    }

    private static Map<String, String> form(HttpExchange exchange) throws IOException {
        Map<String, String> fields = new HashMap<>();
        for (String pair : new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8).split("&")) {
            String[] keyValue = pair.split("=", 2);
            if (keyValue.length == 2) fields.put(keyValue[0], URLDecoder.decode(keyValue[1], StandardCharsets.UTF_8));
        }
        return fields;
    }

    private static void page(HttpExchange exchange, String title, String body) throws IOException {
        page(exchange, 200, title, body);
    }

    private static void page(HttpExchange exchange, int status, String title, String body) throws IOException {
        byte[] html = ("<!doctype html><html><head><meta charset=\"utf-8\"><title>" + title + "</title></head><body>"
                + body + "</body></html>").getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/html; charset=utf-8");
        exchange.sendResponseHeaders(status, html.length);
        exchange.getResponseBody().write(html);
        exchange.close();
    }

    private static void redirect(HttpExchange exchange, String to) throws IOException {
        exchange.getResponseHeaders().set("Location", to);
        exchange.sendResponseHeaders(303, -1);
        exchange.close();
    }

    /** A text as a JavaScript string, which nothing in it can end: the fixture runs on the JDK alone, without a JSON library. */
    private static String jsString(String text) {
        return "\"" + text.replace("\\", "\\\\").replace("\"", "\\\"").replace("<", "\\u003c").replace("\n", "\\n") + "\"";
    }

    private static String escape(String text) {
        return text == null ? "" : text.replace("&", "&amp;").replace("<", "&lt;");
    }
}
