# Sites to try JTests on

To try JTests before pointing it at your own application, use a site made for practising test automation, or the
project's own fixture shop, on your computer. The three public sites below have a login form, which lets you try
JTests' login as well as its guide.

| Site | Address to add in JTests | What it offers |
|---|---|---|
| **SauceDemo**, Sauce Labs' demo shop | `https://www.saucedemo.com/` | A realistic shop: login, products, cart, checkout. It also has a locked-out user and error cases. |
| **The Internet** | `https://the-internet.herokuapp.com/login` | Small pages that each do one thing (login, checkboxes, dropdowns, hover): the easiest place to start. |
| **OrangeHRM demo** | `https://opensource-demo.orangehrmlive.com/` | An HR application: menus, forms, tables. |

These sites show their test usernames and passwords on their own login page. Read them there and give them to JTests:
click **No login** in the bar above every view, or **give it** in *Sites*. As for any site, JTests keeps a login in
memory only, for the session.

## On your own computer: the fixture shop

The project's own tests drive a small shop: a login (drawn by a script after the page has loaded, as a single-page
application does), a home page with a search box, an orders page with a form, a profile page, and a help page with a
menu, two routes (`#/faq`) and a button to a contact form that no link leads to. In a clone of the
project, once `scripts/linux/setup.sh` has run, it starts on its own:

```bash
scripts/linux/fixture.local.sh                # http://127.0.0.1:18080/   (Windows: scripts\windows\fixture.local.bat)
scripts/linux/fixture.local.sh --port 18090
```

It serves this computer only (127.0.0.1), and nothing leaves it if the model is local too. Its login, which it prints
when it starts: `alice.tester` / `s3cret-Pa55`. Add `http://127.0.0.1:18080/` as a site, and ask, for example, "Order
a Tea and check the order is saved". Ctrl+C stops it. It keeps nothing: an order is answered, not stored.

## A first test

1. **Add the site:** in *Sites*, *+ New site*: SauceDemo with the address above; then give its login.
2. **Map it:** in *Build*, *Analyse the site*, for the model to know its pages.
3. **Say the steps:** create a test, then say in the chat what it should do, a step per line: "Add the backpack to the
   cart", then "Check the cart shows 1 item". JTests adds each step, out of sight, and saves the test.
4. **Show and run:** *Demo* shows it in a window; *Test* runs it.

The integrated model, Qwen3-1.7B from its model pack, guides short flows like that one. For longer ones such as a
checkout, a larger model guides better: Ollama with a 7B model or more, or Claude.

## Before you start

- **They are someone else's servers.** They are published for practice, but run your tests now and then, never in a
  loop or as a load test, and follow each site's own terms.
- **Claude reads the page.** If Claude is the model, the page's content goes to Anthropic. That is harmless on these
  demo sites; think about it before you use Claude on your own application.
- **They can change.** These sites are not JTests': their pages, logins or addresses may change, and a test that
  passed may then fail.

SauceDemo, Sauce Labs, The Internet and OrangeHRM are named here only to say where JTests can be tried. They are
trademarks of their respective owners, and JTests is not affiliated with any of them.

## More sites

Lists of practice sites, kept by others:

- [A curated list of sites to practice testing on](https://github.com/JapneetSachdeva1/free-sites-to-practice-testing)
- [Best Selenium practice websites (BugBug)](https://bugbug.io/blog/software-testing/best-selenium-practice-websites/)
