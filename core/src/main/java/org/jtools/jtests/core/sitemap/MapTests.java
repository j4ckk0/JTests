package org.jtools.jtests.core.sitemap;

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

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.jtools.jtests.core.step.BrowserStep;

/**
 * The tests a site's map suggests by itself, no model asked: each page its links reach opened, each form filled and
 * sent, each required field left empty. Each is a list of moves with the names the map holds and no others, from the
 * site's first page after the login, and what the site should then show; {@code build.MapTestBuilder} does them on the
 * site and makes them a test. Never a form that asks for a password or a file, a way out, or what deletes.
 */
public final class MapTests {

    public enum Kind { PAGE, FORM, REQUIRED }

    /**
     * A test suggested: what it is of, a few words to name it by, the page it starts on, the page it ends on or fills
     * a form of, its moves, what the last one should show, and whether it sends data the site may keep.
     */
    public record Suggestion(Kind kind, String title, String start, String page, List<Move> moves, Shown shown, boolean writes) {
        public Suggestion {
            moves = List.copyOf(moves);
        }

        /** The same test, its moves as they were done on the site. */
        public Suggestion done(List<Move> moves) { return new Suggestion(kind, title, start, page, moves, shown, writes); }

        /** The test as a person asks it: its moves between semicolons, the last with what the site then shows. */
        public String request() { return request(shown); }

        /** The same, what is checked in the end being that: a check that could not be made may leave its place to another. */
        public String request(Shown checked) {
            String said = String.join("; ", moves.stream().map(Move::said).toList()) + " and check that " + checked.said();
            return Character.toUpperCase(said.charAt(0)) + said.substring(1);
        }
    }

    /** What a test does, one thing at a time, on an element by its name in the map. */
    public sealed interface Move {
        String said();
    }

    /**
     * A link followed to the page {@code to}: {@code menu} the button that shows it when the page hides it (empty when
     * no page tells of one), and what that page shows that the one before does not (null when the map holds nothing),
     * {@code others} telling it as well, best first: a page may greet its user by the hour, or be headed by this week's
     * dates, which the map read once. An empty {@code link}: the one that leads to that page, whatever its name.
     */
    public record Follow(String link, String menu, String to, Shown shown, List<Shown> others) implements Move {
        public Follow {
            others = List.copyOf(others);
        }

        public Follow byAddress() { return new Follow("", menu, to, shown, others); }

        @Override
        public String said() { return link.isEmpty() ? "click the link to \"" + to + "\"" : "click the link \"" + link + "\""; }
    }

    /** A form's button that shows another form. */
    public record Open(String button) implements Move {
        @Override
        public String said() { return "click the button \"" + button + "\""; }
    }

    public record Type(String role, String field, String value) implements Move {
        @Override
        public String said() { return "type \"" + value + "\" in the field \"" + field + "\""; }
    }

    public record Tick(String role, String field) implements Move {
        @Override
        public String said() { return "tick \"" + field + "\""; }
    }

    /** A choice made in a list, whichever it offers first: the map does not hold them. */
    public record Choose(String role, String field) implements Move {
        @Override
        public String said() { return "choose the first option in the list \"" + field + "\""; }
    }

    /**
     * The button that sends the form pressed; {@code to}: the page the analysis saw it lead to, empty when it saw none;
     * {@code others}: what tells it too, as a link's.
     */
    public record Press(String button, String to, List<Shown> others) implements Move {
        public Press {
            others = List.copyOf(others);
        }

        @Override
        public String said() { return "click the button \"" + button + "\""; }
    }

    /** What the site should show once the test is done. */
    public sealed interface Shown {
        String said();
    }

    public record Heading(String text) implements Shown {
        @Override
        public String said() { return "the page shows the heading \"" + text + "\""; }
    }

    public record Title(String text) implements Shown {
        @Override
        public String said() { return "the page's title is \"" + text + "\""; }
    }

    /** A button or a field. */
    public record Control(String role, String name) implements Shown {
        @Override
        public String said() { return "the page shows the " + role + " \"" + name + "\""; }
    }

    /** One of the values typed, as a text of the page: the site took them. */
    public record Typed(List<String> values) implements Shown {
        public Typed {
            values = List.copyOf(values);
        }

        @Override
        public String said() { return "the page shows \"" + values.getFirst() + "\""; }
    }

    /** The field left empty, still asked. */
    public record StillAsks(String role, String field) implements Shown {
        @Override
        public String said() { return "the page still shows the field \"" + field + "\""; }
    }

    /** The longest way to a page, in clicks: beyond, a test says more of the way than of the page. */
    static final int LONGEST_WAY = 4;
    /** How many of a page's buttons and fields may tell it: past those, the page is no longer the one the map read. */
    private static final int MOST_CONTROLS = 5;
    /** How many required fields of a form are left empty, each in a test of its own. */
    static final int MOST_REQUIRED = 3;

    private static final Pattern FIELD = Pattern.compile("^(\\w+) \"(.*)\"(?: \\(([a-z, -]+)\\))?$");
    private static final Pattern CONTROL = Pattern.compile("^(\\w+) \"(.*)\"(?: ×\\d+| \\([a-z, -]+\\))?$");
    /** A page that tells of an error: nothing a user goes to. */
    private static final Pattern ERROR = Pattern.compile("(?iu)(^|\\W)(404|error|erreur|not found|introuvable|forbidden)(\\W|$)");

    /** What only a person can answer: such a form is never sent. */
    private static final Pattern CAPTCHA = Pattern.compile("(?iu)captcha");
    /** A form's button that ends something rather than sending what is typed: "Close Issue". */
    private static final Pattern ENDS = Pattern.compile("(?iu)(close|archive|block|ban|revoke|merge|leave|disable|deactivate|fermer|cl[oô]turer|archiver|bloquer|quitter|d[ée]sactiver)(?!\\p{L})");
    private static final Pattern PASSWORD = Pattern.compile("(?iu)pass\\s?word|mot de passe|passwort|contrase[nñ]a");
    private static final Pattern SEARCH = Pattern.compile("(?iu)(^|\\P{L})(search|find|filter|rechercher?|chercher|trouver|filtrer)(\\P{L}|$)");

    /** A number, but not one that ends a name: "OAuth2". */
    private static final Pattern NUMBER = Pattern.compile("(?<![\\p{L}\\p{N}])\\p{N}+");

    /** How a value made up for a text field begins: the page shows it nowhere else. */
    static final String OWN_VALUE = "Test-";

    /** The day a test types: the same at each run. */
    private static final String DAY = "2030-01-15";

    private record Field(String role, String name, String type, boolean required) {
        boolean sameName(Field other) { return role.equals(other.role) && name.equals(other.name); }
    }

    private final SiteMap map;
    /** The clicks that lead to each page from the first one, by the page's key. */
    private final Map<String, List<Move>> ways = new LinkedHashMap<>();
    /** The page whose link leads to each one, on that way. */
    private final Map<String, SiteMap.Page> from = new HashMap<>();
    /** The menu each link is in, as a page tells it: a site's menu, on every page, is opened by the analysis on the first only. */
    private final Map<SiteMap.Link, String> menus = new HashMap<>();
    private String start = "";
    /** On how many pages each heading shows: one on several says nothing of the page. */
    private final Map<String, Integer> shownOn = new HashMap<>();

    private MapTests(SiteMap map) {
        this.map = map;
        for (SiteMap.Page page : map.pages()) {
            page.headings().stream().distinct().forEach(heading -> shownOn.merge(heading, 1, Integer::sum));
            page.links().stream().filter(link -> !link.menu().isEmpty()).forEach(link -> menus.putIfAbsent(link, link.menu()));
        }
    }

    /** The tests that map suggests: those of its pages, then those of its forms; none of an empty map. */
    public static List<Suggestion> of(SiteMap map) {
        return new MapTests(map).suggest();
    }

    private List<Suggestion> suggest() {
        List<Suggestion> pages = new ArrayList<>(), forms = new ArrayList<>();
        // the first page a login does not hide: where each test starts
        SiteMap.Page first = map.pages().stream().filter(page -> !asksForALogin(page)).findFirst().orElse(null);
        if (first == null) return List.of();
        start = first.key();
        findWays(first);
        List<SiteMap.Form> told = new ArrayList<>();
        Set<String> families = new HashSet<>();
        for (Map.Entry<String, List<Move>> way : ways.entrySet()) {
            SiteMap.Page page = map.page(way.getKey()).orElseThrow();
            if (!way.getValue().isEmpty() && way.getValue().getLast() instanceof Follow last && last.shown() != null
                    // pages that differ by their number only — an order, another — are one page with other data
                    && (PageKey.family(page.key()) == null || families.add(PageKey.family(page.key())))) {
                pages.add(new Suggestion(Kind.PAGE, "Open " + last.link(), start, page.key(), way.getValue(), last.shown(), false));
            }
            for (SiteMap.Form form : page.forms()) {
                // a search in every page's header is one form
                if (!safe(form) || form.sentBy().isEmpty() || told.stream().anyMatch(form::same)) continue;
                told.add(form);
                forms.addAll(ofForm(page, form, way.getValue()));
            }
        }
        pages.addAll(forms);
        return List.copyOf(pages);
    }

    /** The shortest way to each page by the links' names, nearest first; a link the map must not follow is no way. */
    private void findWays(SiteMap.Page first) {
        Queue<SiteMap.Page> next = new ArrayDeque<>(List.of(first));
        ways.put(first.key(), List.of());
        while (!next.isEmpty()) {
            SiteMap.Page page = next.poll();
            List<Move> way = ways.get(page.key());
            if (way.size() >= LONGEST_WAY) continue;
            for (SiteMap.Link link : page.links()) {
                SiteMap.Page to = map.page(link.to()).orElse(null);
                // a button leads there once its form is filled: that is the form's test
                if (to == null || link.byAControl() || ways.containsKey(to.key()) || !sayable(link.name()) || RiskyNames.risky(link.name(), link.to())
                        || !to.forms().stream().allMatch(MapTests::safe) || tellsAnError(link.name(), to)) continue;
                List<Move> longer = new ArrayList<>(way);
                List<Shown> shows = shows(to, page);
                longer.add(new Follow(link.name(), menus.getOrDefault(link, ""), to.key(), first(shows), others(shows)));
                ways.put(to.key(), longer);
                from.put(to.key(), page);
                next.add(to);
            }
        }
    }

    private List<Suggestion> ofForm(SiteMap.Page page, SiteMap.Form form, List<Move> way) {
        Matcher send = CONTROL.matcher(form.sentBy());
        if (!send.matches() || !sayable(send.group(2)) || RiskyNames.risky(send.group(2), "") || ENDS.matcher(send.group(2)).lookingAt()
                || form.fields().stream().anyMatch(field -> CAPTCHA.matcher(field).find())) return List.of();
        List<Field> fields = form.fields().stream().map(MapTests::field).filter(field -> field != null && sayable(field.name())).toList();
        if (fields.isEmpty()) return List.of();
        List<Move> before = new ArrayList<>(way);
        Matcher opens = CONTROL.matcher(form.openedBy());
        if (opens.matches()) before.add(new Open(opens.group(2)));
        // only what the analysis saw lead to a page, sending nothing, is known to keep nothing
        SiteMap.Page led = page.links().stream().filter(link -> link.byAControl() && link.name().equals(send.group(2)))
                .map(link -> map.page(link.to()).orElse(null)).filter(to -> to != null).findFirst().orElse(null);
        boolean writes = led == null || !form.writesStopped().isEmpty();
        List<Shown> shows = led == null ? List.of() : shows(led, page);
        Move press = new Press(send.group(2), led == null ? "" : led.key(), others(shows));
        List<Suggestion> of = new ArrayList<>();
        List<Move> all = new ArrayList<>(before);
        all.addAll(filled(fields, writes));
        all.add(press);
        List<String> typed = fields.stream().filter(MapTests::typed).map(field -> value(field, writes)).filter(value -> value.startsWith(OWN_VALUE)).distinct().toList();
        // what a search shows is not known unless the analysis saw it: what is typed only stays in its field
        boolean search = SEARCH.matcher(send.group(2)).find();
        Shown shown = led != null ? first(shows) : typed.isEmpty() || search ? null : new Typed(typed);
        if (shown != null) of.add(new Suggestion(Kind.FORM, send.group(2), start, page.key(), all, shown, writes));
        for (Field empty : fields.stream().filter(field -> field.required() && typed(field)).limit(MOST_REQUIRED).toList()) {
            List<Move> without = new ArrayList<>(before);
            without.addAll(filled(fields.stream().filter(field -> field != empty).toList(), false));
            without.add(press);
            of.add(new Suggestion(Kind.REQUIRED, send.group(2) + " without " + empty.name(), start, page.key(), without, new StillAsks(empty.role(), empty.name()), false));
        }
        return of;
    }

    /**
     * What that page shows and {@code before} does not, best first — its headings, those of its own before those others
     * have, a title of its own, a button or a field, a title it shares, more buttons and fields —: a check that already
     * held before the last click would pass whatever it does. What may be otherwise at the next visit ({@link #passes})
     * comes after all that lasts, and a title that is but the site's name, as a page may have while it loads, comes last.
     * Empty when the map holds nothing such, and no test is suggested.
     */
    private List<Shown> shows(SiteMap.Page page, SiteMap.Page before) {
        List<Shown> shows = new ArrayList<>();
        page.headings().stream().filter(heading -> sayable(heading) && before.headings().stream().noneMatch(there -> contains(there, heading)))
                .sorted(Comparator.comparing(heading -> shownOn.get(heading) > 1)).map(Heading::new).forEach(shows::add);
        boolean titled = sayable(page.title()) && !page.title().equals(before.title());
        boolean own = titled && map.pages().stream().filter(one -> one.title().equals(page.title())).count() == 1;
        if (own) shows.add(new Title(page.title()));
        Set<String> there = names(before);
        List<Shown> controls = Stream.concat(page.controls().stream(), page.forms().stream().flatMap(form -> Stream.concat(form.fields().stream(), Stream.of(form.sentBy()))))
                .map(CONTROL::matcher).filter(control -> control.matches() && sayable(control.group(2)) && !there.contains(control.group(2)))
                .map(control -> (Shown) new Control(control.group(1), control.group(2))).distinct()
                .sorted(Comparator.comparing(control -> passes(control, page.key()))).limit(MOST_CONTROLS).toList();
        controls.stream().limit(1).forEach(shows::add);
        if (titled && !own) shows.add(new Title(page.title()));
        controls.stream().skip(1).forEach(shows::add);
        return shows.stream().distinct().sorted(Comparator.comparing(shown -> isTheSitesName(shown) ? 2 : passes(shown, page.key()) ? 1 : 0)).toList();
    }

    /**
     * Whether what the page shows may be otherwise at the next visit: it holds a number the page's address does not — a
     * date, a count; "Order 42" is the page's own on {@code /orders/42} — or the user's name, as a greeting by the hour.
     */
    private static boolean passes(Shown shown, String key) {
        String text = textOf(shown);
        if (text.contains(BrowserStep.USERNAME) && !key.contains(BrowserStep.USERNAME)) return true;
        Set<String> own = NUMBER.matcher(key).results().map(MatchResult::group).collect(Collectors.toSet());
        // an id of an address, five digits or more, is written "…" in the page's key
        boolean id = key.contains("/…");
        return NUMBER.matcher(text).results().map(MatchResult::group).anyMatch(number -> !own.contains(number) && !(id && number.length() >= 5));
    }

    /**
     * Whether it is a title that most other pages' titles hold with more: "Shop", when they are "Orders - Shop" and
     * "Your basket - Shop".
     */
    private boolean isTheSitesName(Shown shown) {
        if (!(shown instanceof Title title)) return false;
        List<String> others = map.pages().stream().map(SiteMap.Page::title).filter(one -> !one.isEmpty() && !one.equals(title.text())).toList();
        return !others.isEmpty() && 2 * others.stream().filter(one -> contains(one, title.text())).count() >= others.size();
    }

    private static String textOf(Shown shown) {
        return switch (shown) {
            case Heading heading -> heading.text();
            case Title title -> title.text();
            case Control control -> control.name();
            default -> "";
        };
    }

    private static Shown first(List<Shown> shows) { return shows.isEmpty() ? null : shows.getFirst(); }

    private static List<Shown> others(List<Shown> shows) { return shows.stream().skip(1).toList(); }

    /** Whether a check that the page shows {@code text} would hold on {@code there}: "Owner" is in "Find Owners". */
    private static boolean contains(String there, String text) {
        return there.toLowerCase(Locale.ROOT).contains(text.toLowerCase(Locale.ROOT));
    }

    /** The names of what that page shows: its buttons, its fields, its links. */
    private static Set<String> names(SiteMap.Page page) {
        Set<String> names = new HashSet<>();
        page.links().forEach(link -> names.add(link.name()));
        Stream.concat(page.controls().stream(), page.forms().stream().flatMap(form -> Stream.concat(form.fields().stream(), Stream.of(form.sentBy()))))
                .map(CONTROL::matcher).filter(Matcher::matches).forEach(control -> names.add(control.group(2)));
        return names;
    }

    /**
     * What a user does with those fields. Of a run of radio buttons, one choice, the first is made: many forms cannot
     * be sent before one is, and say so to a person only — their button cannot be pressed.
     */
    private static List<Move> filled(List<Field> fields, boolean creates) {
        List<Move> moves = new ArrayList<>();
        boolean chosen = false;
        for (Field field : fields) {
            boolean radio = field.role().equals("radio");
            if (radio && !chosen) {
                // another group's "Yes" is another button: which one a name finds is not known
                chosen = fields.stream().filter(field::sameName).count() == 1;
                if (chosen) moves.add(new Tick(field.role(), field.name()));
            } else if (!radio) {
                chosen = false;
                Move move = filled(field, creates);
                if (move != null) moves.add(move);
            }
        }
        return moves;
    }

    /** What a user does with that field, {@code creates}: in a form the site keeps; null for one left as it is, not being required. */
    private static Move filled(Field field, boolean creates) {
        if (typed(field)) return new Type(field.role(), field.name(), value(field, creates));
        return switch (field.role()) {
            case "checkbox", "switch" -> field.required() ? new Tick(field.role(), field.name()) : null;
            case "combobox", "listbox" -> field.required() ? new Choose(field.role(), field.name()) : null;
            default -> null;
        };
    }

    private static boolean typed(Field field) {
        return field.role().equals("textbox") || field.role().equals("searchbox") || field.role().equals("spinbutton");
    }

    /**
     * A value its type takes, else one its name asks for: the words a site's developers use, in English and in French.
     * What the site keeps gets the run's number: many sites take a name, an e-mail address, once.
     */
    private static String value(Field field, boolean creates) {
        String name = field.name().toLowerCase(Locale.ROOT);
        String type = !field.type().isEmpty() && !field.type().equals("text") ? field.type()
                : name.matches(".*(e-?mail|courriel).*") ? "email"
                : name.matches(".*(phone|mobile|t[ée]l[ée]phone).*") ? "tel"
                : name.matches(".*(zip|postal|quantity|quantit[ée]|amount|montant|number of).*") || field.role().equals("spinbutton") ? "number" : "";
        return switch (type) {
            case "email" -> creates ? "test-" + BrowserStep.RUN + "@example.com" : FormValues.EMAIL;
            case "tel" -> FormValues.TELEPHONE;
            case "number" -> name.matches(".*(zip|postal).*") ? "75001" : FormValues.NUMBER;
            case "url" -> FormValues.ADDRESS;
            case "date" -> DAY;
            case "time" -> FormValues.TIME;
            case "datetime-local" -> DAY + "T" + FormValues.TIME;
            case "month" -> "2030-01";
            case "week" -> "2030-W03";
            // a value of its own, which the page shows nowhere else, without a space: a name of a project may take none
            default -> OWN_VALUE + shortened(field.name()) + (creates ? "-" + BrowserStep.RUN : "");
        };
    }

    private static String shortened(String name) {
        String plain = name.replaceAll("[^\\p{L}\\p{N}]+", "-").replaceAll("^-|-$", "");
        return plain.length() <= 20 ? plain : plain.substring(0, 20).replaceAll("-[^-]*$", "");
    }

    private static Field field(String written) {
        Matcher field = FIELD.matcher(written);
        if (!field.matches()) return null;
        List<String> about = field.group(3) == null ? List.of() : List.of(field.group(3).split(", "));
        return new Field(field.group(1), field.group(2), about.stream().filter(one -> !one.equals("required")).findFirst().orElse(""),
                about.contains("required"));
    }

    /** Whether it is the page before the login, which the map has first: its password field may be in no form. */
    private static boolean asksForALogin(SiteMap.Page page) {
        return !page.forms().stream().allMatch(MapTests::safe) || page.links().isEmpty() && page.controls().stream().anyMatch(control -> PASSWORD.matcher(control).find());
    }

    private static boolean safe(SiteMap.Form form) {
        return form.fields().stream().map(MapTests::field).noneMatch(field -> field != null && (field.type().equals("password") || field.type().equals("file")));
    }

    private static boolean tellsAnError(String link, SiteMap.Page to) {
        return ERROR.matcher(link).find() || ERROR.matcher(to.title()).find() || to.headings().stream().limit(1).anyMatch(one -> ERROR.matcher(one).find());
    }

    /** A name a request can quote: with letters, and without the marks a request is cut at. */
    private static boolean sayable(String name) {
        return name.length() <= 80 && name.matches("(?s).*\\p{L}{2}.*") && !name.matches("(?s).*[\";“”«»\\n].*");
    }
}
