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

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jtools.jtests.core.Credentials;
import org.jtools.jtests.core.JTestsException;
import org.jtools.jtests.core.OwnAddress;
import org.jtools.jtests.core.WebAddress;

/**
 * The sites to test, kept in the {@link Workspace}, and their logins: in memory only, one per site, gone when the
 * program stops. JTests itself is never saved as one.
 */
public final class Sites {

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

    public List<Site> all() { return workspace.sites(); }

    /** The site of that id, or a refusal the user can act on. */
    public Site require(String id) {
        return all().stream().filter(site -> site.id().equals(id)).findFirst()
                .orElseThrow(() -> new JTestsException("No site \"" + id + "\": choose one, or add it."));
    }

    /**
     * Adds a site, or renames and readdresses one: {@code id} empty for a new one, its id then made of its name. Its
     * address is refused when it is JTests' own page, which its tests would act on.
     */
    public Site save(String id, String name, String url) {
        synchronized (lock) {
            ownAddress.refuseItself(url);
            if (name == null || name.isBlank()) throw new JTestsException("Give the site a name.");
            String address = WebAddress.parse(url).toString();
            List<Site> sites = new ArrayList<>(all());
            Site saved;
            if (id == null || id.isEmpty()) {
                saved = new Site(newSiteId(name, sites), name.strip(), address);
                sites.add(saved);
            } else {
                require(id);
                saved = new Site(id, name.strip(), address);
                sites.replaceAll(site -> site.id().equals(id) ? saved : site);
            }
            workspace.saveSites(sites);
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
        for (int i = 2; idTaken(sites, id); i++) id = base + "-" + i;
        return id;
    }

    private static boolean idTaken(List<Site> sites, String id) {
        return sites.stream().anyMatch(site -> site.id().equals(id));
    }
}
