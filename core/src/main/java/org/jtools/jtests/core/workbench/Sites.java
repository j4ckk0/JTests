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

import java.net.URI;
import java.net.URISyntaxException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.OwnAddress;
import org.jtools.jtests.core.WebAddress;

/**
 * The sites to test, kept in the {@link Workspace}, and their logins: in memory only, one per site, gone when the
 * program stops. JTests itself is never saved as one, nor an address holding a login ({@code user:password@}), which
 * the tests' files, the runs and the API would carry.
 */
public final class Sites {

    private static final Logger LOG = Logger.getLogger(Sites.class.getName());

    private final Workspace workspace;
    private final OwnAddress ownAddress;
    /** The workbench's one lock: a site is not deleted while a test of it is saved. */
    private final Object lock;
    private final Map<String, Credentials> logins = new ConcurrentHashMap<>();

    Sites(Workspace workspace, OwnAddress ownAddress, Object lock) {
        this.workspace = workspace;
        this.ownAddress = ownAddress;
        this.lock = lock;
    }

    /**
     * The sites, none with a login in its address: a login the file holds is taken out of it, the file written again,
     * and the user gives the login for the session instead.
     */
    public List<Site> all() {
        List<Site> sites = workspace.sites();
        if (sites.stream().noneMatch(Sites::holdsLogin)) return sites;
        synchronized (lock) {
            List<Site> read = workspace.sites();
            List<Site> kept = read.stream().map(site -> holdsLogin(site) ? new Site(site.id(), site.name(),
                    WebAddress.withoutLogin(URI.create(site.url())).toString(), site.variantsMaySend()) : site).toList();
            workspace.saveSites(kept);
            // the sites' ids, never their addresses: those held the login
            LOG.warning(() -> "the login in the address of " + read.stream().filter(Sites::holdsLogin).map(Site::id).toList()
                    + " was taken out of it: give it for the session instead");
            return kept;
        }
    }

    private static boolean holdsLogin(Site site) {
        try {
            return WebAddress.holdsLogin(new URI(site.url()));
        } catch (URISyntaxException notAnAddress) {
            return false;
        }
    }

    /** The site of that id, or a refusal the user can act on. */
    public Site require(String id) {
        return all().stream().filter(site -> site.id().equals(id)).findFirst()
                .orElseThrow(() -> new JTestsException("No site \"" + id + "\": choose one, or add it."));
    }

    /**
     * Adds a site, or renames and readdresses one: {@code id} empty for a new one, its id then made of its name. Its
     * address is refused when it is JTests' own page, which its tests would act on, or when it holds a login.
     */
    public Site save(String id, String name, String url) {
        synchronized (lock) {
            ownAddress.refuseItself(url);
            if (name == null || name.isBlank()) throw new JTestsException("Give the site a name.");
            URI parsed = WebAddress.parse(url);
            if (WebAddress.holdsLogin(parsed)) {
                throw new JTestsException("Take the login out of the address (user:password@): give it for the session instead, in the bar "
                        + "above the views — JTests keeps a login in memory only, never in a file.");
            }
            String address = parsed.toString();
            List<Site> sites = new ArrayList<>(all());
            Site saved;
            if (id == null || id.isEmpty()) {
                saved = new Site(newSiteId(name, sites), name.strip(), address);
                sites.add(saved);
            } else {
                // readdressed, it is another site: its variants are asked again whether they may send its forms
                Site before = require(id);
                saved = new Site(id, name.strip(), address, before.variantsMaySend() && before.url().equals(address));
                sites.replaceAll(site -> site.id().equals(id) ? saved : site);
            }
            workspace.saveSites(sites);
            return saved;
        }
    }

    /**
     * Lets a test's variants send the site's forms, or no longer: what they type, the site may keep — a transfer of
     * 5,000, a name of 1,000 characters. Asked once, kept with the site.
     */
    public Site letVariantsSend(String id, boolean allowed) {
        synchronized (lock) {
            Site saved = require(id).withVariantsMaySend(allowed);
            workspace.saveSites(all().stream().map(site -> site.id().equals(id) ? saved : site).toList());
            return saved;
        }
    }

    /** Removes a site from the list, once it has no tests nor suites left: they are the user's work. */
    public void delete(String id) {
        synchronized (lock) {
            require(id);
            if (!workspace.javaClasses(id).isEmpty()) throw new JTestsException("This site has tests and suites: delete them first.");
            workspace.saveSites(all().stream().filter(site -> !site.id().equals(id)).toList());
            // its runs go with it: a site added later under the same name must not inherit them
            workspace.deleteSiteFolder(id);
            logins.remove(id);
        }
    }

    /** Sets a site's login for this session: kept in memory, never written. */
    public void setLogin(String siteId, String username, String password) {
        require(siteId);
        logins.put(siteId, new Credentials(username, password));
    }

    public void forgetLogin(String siteId) { logins.remove(siteId); }

    public boolean hasLogin(String siteId) { return !login(siteId).isEmpty(); }

    public Credentials login(String siteId) { return logins.getOrDefault(siteId, Credentials.none()); }

    /** Whether a text is the username or the password of a login given this session: one that must go nowhere else. */
    public boolean isLogin(String text) {
        if (text == null || text.isEmpty()) return false;
        return logins.values().stream().anyMatch(login -> text.equals(login.username()) || text.equals(login.password()));
    }

    private static String newSiteId(String name, List<Site> sites) {
        String base = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-+|-+$", "");
        if (base.isEmpty()) base = "site";
        if (base.length() > 32) base = base.substring(0, 32);
        String id = base;
        // "new" is the page's address for a site being added (/sites/new): no site has it
        for (int i = 2; idTaken(sites, id) || id.equals("new"); i++) id = base + "-" + i;
        return id;
    }

    private static boolean idTaken(List<Site> sites, String id) {
        return sites.stream().anyMatch(site -> site.id().equals(id));
    }
}
