# Web components at 62.5 percent on the Respondr skin

Topic branch `fix/web-component-rem-scale-r2` in uPortal, from `origin/feat/uportal-6` at
`133e7924a`. It replaces `fix/web-component-rem-scale` (head `219dc6b55`), whose history added and
then removed eight screenshots. The owner chose scale on the host (option 1 below) with the factor
1.4, one value in Respondr's `common.scss`.

## The finding

The Respondr skin sets `html { font-size: 10px }` and `body { font-size: 14px }`
(`uPortal-webapp/src/main/webapp/media/skins/respondr/common/scss/common.scss:31`, the same in
5.17.9). The web components render into shadow roots with the Bootstrap 6 sheet
(`uPortal-webcomponents/src/lib/styles/bootstrap.scss`). Bootstrap 6 gives its sizes in rem, and a
rem inside a shadow root resolves against the page's `html` element. On the portal page every rem
in the components is 10 px instead of 16 px.

Text that the components don't size, such as a paragraph, inherits the page body's 14 px and
looks right. Everything Bootstrap sizes shrinks: buttons and inputs have 10 px text and are 24.5 px
tall, small buttons have 8.75 px text, and paddings, gaps, radii and headings shrink the same way.

The components' browser tests run on Chromium's 16 px root, so none of them could see this.

### The components

Every component extends `UpElement` (`src/lib/up-element.ts`), whose `static styles` are the
shared Bootstrap 6 sheet and `hostStyles`. Each adds a small sheet of its own. None of them set a
font size on the host or compensate for the root in any other way.

| Element | Entry | Bootstrap 6 parts it renders |
| --- | --- | --- |
| `up-background-preference` | own | alert, `btn-sm`, list group, spinner |
| `up-favorites` | own | alert, `btn-sm`, `btn-icon`, `btn-close`, list group, spinner |
| `up-popular-portlets` | own | alert, `btn-sm`, `form-control-sm` (select), pagination, table, spinner |
| `up-reset-my-layout` | own | alert, `btn`, `btn-sm`, spinner |
| `up-search` | own | alert, `btn-sm`, list group, `nav-pills`, spinner |
| `up-search-box` | inside `up-search` and the launcher | `form-control`, input group, `btn`, list group |
| `up-search-launcher` | loaded by `up-search` | `up-search-box` only |
| `up-self-edit-account` | own | alert, `btn`, `btn-sm`, `form-control`, table, spinner |
| `up-session-timeout` | own | alert, `btn`, dialog |
| `up-user-locale` | own | alert, `btn-sm`, `form-field`, radio, spinner |

### Rem lengths in the component sheet

Counted in the compiled component sheet (Bootstrap 6.0.0-alpha.1 with the partials that
`bootstrap.scss` uses), 143 rem lengths in 94 declarations:

* 55 tokens on `:root, :host`, such as `--body-font-size: 1rem`, `--btn-input-min-height:
  2.375rem`, `--spacer-*`, `--radius-*`, `--font-size-*` and the shadows. Derived tokens such as
  `--btn-input-font-size: var(--body-font-size)` follow them.
* 28 tokens set on a component class, not on the host: `.table` cell padding, `.nav` gaps and
  paddings, `.dialog` padding and margin, `.radio` size, `.btn-close` size, the select arrow
  position, `kbd`. Redefining tokens on `:host` doesn't reach these, because the class rule sets
  them again on the element.
* 11 declarations that use rem directly: `.form-field` and `.form-group` gap, the stacked table's
  label margin (6 rules) and the dialog slide transforms (2).
* No rem in `@media` or `@container` queries.

The components' own sheets add 7 more: icon sizes in `up-favorites`, `up-search-box`, `up-search`
and `up-popular-portlets`, the suggestion list height in `up-search-box`, and `max-width: 24rem`
on `up-search-launcher`. The `var(--font-size-lg, 1.25rem)` fallbacks only apply when the token is
missing, which doesn't happen.

## Sizes: 5.17, Bootstrap 6 and today

Measured in Chromium 1243 (`/opt/pw-browsers/chromium-1243`, Playwright 1.64.0) with about 14 GB of
memory free. "5.17" is the 5.17.9 JSP markup under the 5.17.9 Respondr skin compiled against
Bootstrap 5.3.8, the version 5.17.9 pins. "Bootstrap 6" is the component sheet in a shadow root on a
16 px root. "Today" is the same sheet on Respondr's 10 px root and 14 px body. "Scale 1.6" and "Scale
1.4" are the prototype below with `--up-rem-scale` at those values. Sizes are text size / height in
CSS pixels. Padding is block / inline.

| Component (5.17 view) | Control | 5.17 | Bootstrap 6 | Today | Scale 1.6 | Scale 1.4 |
| --- | --- | --- | --- | --- | --- | --- |
| `up-reset-my-layout` (`reset-begin.jsp`) | primary button | 14 / 34 | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| `up-user-locale` (`selectLocale.jsp`) | Update button | 14 / 34 | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| | radio | 14 px | 20 px | 12.5 px | 20 px | 17.5 px |
| | heading | 17.5 (`h2.title`) | 20 | 12.5 | 20 | 17.5 |
| `up-self-edit-account` (`update-password/enterPassword.jsp`) | button | 14 / 34 | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| | password input | 14 / 27 (no class) | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| | table cell padding | 5 / 5 | 8 / 8 | 5 / 5 | 8 / 8 | 7 / 7 |
| `up-favorites` (`Favorites/view.jsp`) | list item height, padding | 33, 5 / 10 | 32, 6 / 16 | 25.5, 3.75 / 10 | 30, 6 / 16 | 28.5, 5.25 / 14 |
| | small button | no 5.17 control | 14 / 32 | 8.75 / 20.1 | 14 / 32 | 12.25 / 28 |
| `up-popular-portlets` (`listPortlets.jsp`) | days select, pagination | DataTables, 14 px text | 14 / 32 | 8.75 / 20.1 | 14 / 32 | 12.25 / 28 |
| | table cell | 14 / 31.5, padding 5 | 14 / 34.5, padding 8 | 14 / 26.5, padding 5 | 14 / 32.5, padding 8 | 14 / 30.5, padding 7 |
| `up-search` (`Search/search.jsp`) | search input, button | 14 / 34 | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| | result tab (`nav-link`) | jQuery UI tabs | 16 / 32 | 14 / 25.5 | 14 / 30 | 14 / 28.5 |
| `up-session-timeout` (`SessionTimeout/body.jsp`) | button | 14 / 34 | 16 / 38 | 10 / 24.5 | 16 / 38 | 14 / 33.5 |
| | dialog body padding | 10 | 16 | 10 | 16 | 14 |
| every component | alert padding | 10 | 16 | 10 | 16 | 14 |
| `up-background-preference` (`viewBackgroundPreference.jsp`) | small button | image buttons, not measured | 14 / 32 | 8.75 / 20.1 | 14 / 32 | 12.25 / 28 |

How to read it:

* In 5.17 the buttons and inputs are 14 px / 34 px because Respondr resets them in px "to match
  Bootstrap 3 behavior" (`.portal .btn` and `.portal .form-control`, `common.scss:176` to `199`).
  Alerts, list items, table cells and the modal body kept Bootstrap 5's rem padding, so in 5.17 they
  were already shrunk by the 10 px root.
* Text that inherits stays 14 px in every column, because it comes from Respondr's body.
* At scale 1.6 the components match Bootstrap 6's intent, but their buttons and inputs have 16 px
  text beside 14 px body text. At scale 1.4 they match 5.17 within half a pixel and match
  Respondr's 14 px body.

The per-component numbers come from the built components on a page with the current Respondr skin
(five components, screenshotted on the first branch) and from the shared classes in a shadow root (the rest).
Method, so another session can repeat it:

1. `git show v5.17.9:<path>` for the skin and the JSPs. The tag is on
   `uPortal-Project/uPortal`, not on the fork.
2. `npm pack bootstrap@5.3.8`, then compile each skin's `defaultSkin.scss` with the
   workspace's `sass` and `--load-path=<bootstrap>/scss`, as `uPortal-webapp/package.json` does.
3. Compile `bootstrap.scss` with `--load-path=node_modules`.
4. In Playwright, set the 5.17 markup as page content with the 5.17 CSS, and the component markup
   in a shadow root with the component CSS adopted. Read `getComputedStyle` and
   `getBoundingClientRect`. Write `<!doctype html>` first: in quirks mode tables don't inherit the
   font size.
5. For the screenshots, `vp build` with and without the prototype, then load the built entries
   on a page with the current Respondr CSS, with `page.route` answering the REST calls with the
   test data of each component's browser test.

## Screenshots

At deviceScaleFactor 2, on the current Respondr skin, before and after the prototype (factor 1.4
from the skin), in `web-component-rem-scale/`:

`up-reset-my-layout-before.png` and `up-reset-my-layout-after.png`. The same pairs for
`up-user-locale`, `up-self-edit-account`, `up-favorites` and `up-popular-portlets` are in commit
`e935cd0ab` on `fix/web-component-rem-scale`. One pair shows the change.

## The prototype: scale on the host

* `src/lib/styles/rem-scale.ts` holds `scaleRem()`, which rewrites every rem length in a stylesheet
  as `calc(<n> * var(--up-rem))`, and `remScaleHost`, which sets `--up-rem: calc(1rem *
  var(--up-rem-scale, 1))` on `:host`.
* `shared-styles.ts` applies `scaleRem()` to the compiled Bootstrap sheet once, when the module
  loads, and appends `remScaleHost`. Every component still shares one constructable sheet.
* The component sheets of `up-favorites`, `up-search` and `up-popular-portlets` write their icon
  sizes, and `up-search-box` its suggestion list height, as multiples of `--up-rem`. The icon of
  `up-search-box` takes `width: 1em; height: 1em`, the size of the button text, exactly as
  `fix/header-search-look` writes it. A merge of both still conflicts in `up-search-box.ts`,
  because that branch adds its `.submit.icon-only` color block right above the same lines. Keep
  both: the color block, then the comment and `.icon`. The merged tree passes `vp check` and its
  tests (1549, as the reviewer ran them).
* The skin sets the 10 px root and also sets the correction. Respondr's `common.scss` sets
  `:root { --up-rem-scale: 1.4; }` beside `html { font-size: 10px }`. The property inherits
  through every shadow root, and one rule applies to every component. 1.4 turns the 10 px root into
  14 px, the size of Respondr's body text and of the 5.17 controls. 1.6 would give Bootstrap's 16 px.
* The components' own default is 1, so on a page with a 16 px root and no factor they come out at
  Bootstrap's sizes. A skin built on Respondr's `common.scss` inherits the rule. A skin with its own
  root font size sets the variable itself.
* Earlier versions of this branch put the default in the components (1.6, then 1.4). On a 16 px
  root that made them 1.4 times too large, which is wrong outside Respondr.

The rewrite covers all 143 rem lengths of the shared sheet, including the 39 that a token-only
override on `:host` would miss. Redefining the 55 host tokens with a factor alone would
fix buttons, inputs and spacers, but not table cells, nav links, dialog padding, radios, the close
button or form-field gaps. It would also copy every Bootstrap value into uPortal, to be checked on
each Bootstrap update.

The prototype leaves these open:

* `up-search-launcher`'s `max-width: 24rem` is unchanged here. The `fix/header-search-look` branch
  sizes the header search. See "The header search box" below for how the two branches combine.
* `scaleRem()` leaves at-rule preludes such as `@media (width >= 40rem)` as they are, because
  `var()` isn't allowed there. Such a query keeps resolving against the browser's initial font
  size. The sheet has none today.
* The light DOM of the portal (portlets, the theme, the header) isn't touched.
* A site that sets `--up-rem-scale` to the wrong value for its root, or a skin with a 10 px root
  that doesn't set it, gets components that are too large or too small, and no check reports it.
  The tests don't read the factor from `common.scss`. The browser test sets the same value on the
  document root as the skin would.
* Respondr's 10 px root is in px. Under Respondr the components ignore the font size the user chose
  in the browser, with or without the prototype.

Tests:

* `src/components/up-reset-my-layout/up-reset-my-layout.root-font.browser.test.ts` renders the
  real component on a 10 px root with a 14 px body and `--up-rem-scale: 1.4` on the document root,
  as Respondr sets them. That checks that the shadow root inherits the factor. It
  expects the primary button at 14 px text and 33.5 px height (Chromium lays out the computed
  33.25 px at 33.5). Without the prototype it fails with `expected { fontSize: 10, height: 24.5 }
  to deeply equal { fontSize: 14, height: 33.5 }`. A second case runs on a 16 px root without a
  factor and expects Bootstrap's 16 px and 38 px.
* `src/lib/styles/rem-scale.unit.test.ts` covers the rewrite: negative lengths, `clamp()`, and
  other units and words that end in "rem".
* `npm run test` (52 files, 1539 tests, coverage thresholds met) and `vp check` pass in the
  workspace, with Chromium 1243 through a symlinked `PLAYWRIGHT_BROWSERS_PATH`. They also passed
  with the earlier defaults in the components.
* The compiled skin has the rule (Bootstrap 5.3.8, the workspace's `sass`). `stylelint` reports the
  same 501 findings on `common.scss` as on the tip, none on the new lines.

## The header search box

Measured with a temporary browser test, `up-search-launcher` on a 10 px root with a 14 px body and
the factor 1.4 on the document root, against the numbers of `fix/header-search-look` at `86fecb809` (field 34 px, text 14 px, padding
6 px 12 px, icon 14 px):

| Tree | Field height | Text | Padding | Icon |
| --- | --- | --- | --- | --- |
| this branch alone | 33.5 | 14 | 5.25 / 10.5 | 14 |
| `fix/header-search-look` alone | 34 | 14 | 6 / 12 | 14 |
| both | 34 | 14 | 6 / 12 | 14 |

With both branches, the launcher keeps the header branch's px sizes on a 10 px root and on a 16 px
root. Its px tokens are set on the `up-search-box` element from the launcher's shadow root, and the
cascade puts a rule from outside a shadow root before the box's own `:host` rule. Both branches set the
`up-search-box` icon to `1em` with the same lines. They still conflict next to it, as described
under the prototype above.

All tests of both branches in `up-search`, `up-reset-my-layout` and `src/lib/styles` pass on the
combined tree (257 tests), including the header branch's "leaves the box of the search channel as
it was" unchanged. With the factor in the components it failed (22.4 px text on a 16 px root).

## Options

### 1. Scale on the host (the prototype)

The components multiply their rem lengths by a factor the skin sets on `:root`. Respondr gets one
new rule beside its 10 px root. Light-DOM portlets don't change.

A skin built on Respondr's `common.scss` inherits the rule and doesn't change. A skin with its own
10 px root sets `--up-rem-scale` itself, or its components stay at 62.5 percent. A skin with a
16 px root doesn't need to set it. `docs/UPGRADING-6.0.md` has the entry.

The factor is 1.4, to match 5.17 and Respondr's 14 px body. 1.6 would give Bootstrap 6's sizes.
It is one value in `common.scss`. The browser test repeats it.

### 2. Remove the 10 px root from Respondr

The components are right without any change in them. Everything else in the light DOM changes. The
compiled Respondr skin has 1,062 rem lengths (173 in custom properties, 847 in other
declarations), nearly all of them Bootstrap 5.3.8's, plus 11 of Respondr's own in 7 files. Every
Bootstrap 5 class in the theme and in every portlet grows by 1.6 times, except the controls that
Respondr already sets in px. Portlets that bring their own CSS in rem change too. I didn't count
those. This is a visual change across the whole portal.

A site whose skin is a copy of Respondr's `common.scss` keeps its 10 px root and still sees the
62.5 percent components. It needs this option's change in its own skin as well.

### 3. Size each component to its 5.17 portlet

Write each component's controls in px, the way Respondr's "match Bootstrap 3" rules do. Each
component then matches its 5.17 portlet, but on a 16 px root (a site without the 10 px root) the
components no longer follow Bootstrap 6 or the site's tokens. The px values would be repeated in
each component and would need their own tests. Scale 1.4 in option 1 gives nearly the same sizes
with one rule.

A site with its own skin sees the 5.17 sizes whatever its root, including where it doesn't want
them.

### 4. Accept

Leave the components at 62.5 percent on Respondr. Buttons with 10 px text and 8.75 px small
buttons are below the size Bootstrap and most readers expect. The small buttons are 20 px tall,
under the 24 px target of WCAG 2.2 (2.5.8) unless they have enough space around them. The axe
check in the browser tests runs on a 16 px root and can't see it.

Sites with their own skin on a 16 px root aren't affected, and sites on Respondr still see small
components.

## Recommendation

Option 1, which the owner chose, with the factor 1.4 in Respondr's `common.scss`. It matches 5.17's
controls and Respondr's 14 px body text. At 1.6 the 16 px buttons looked large beside 14 px labels.
Option 2 is the cleaner end state but changes every page and every portlet, so it belongs in a later
skin topic with its own replay entries. `fix/header-search-look` merges with this branch without
test changes.

## Proposed LOG rows

* MOD-I552 Issue: on the Respondr skin (`html { font-size: 10px }`), every web component renders its
  Bootstrap 6 rem sizes at 62.5 percent. A rem in a shadow root resolves against the page's root.
  Buttons and inputs have 10 px text and are 24.5 px tall, small buttons 8.75 px text and 20.1 px
  (5.17 portlets had 14 px and 34 px). The browser tests run on a 16 px root and didn't see it.
  Fixed on `fix/web-component-rem-scale-r2`, `notes/web-component-rem-scale.md`.
* MOD-D63 The owner chose scale on the host: the components multiply their rem lengths by
  `--up-rem-scale` (default 1), and Respondr's `common.scss` sets it on `:root` beside its 10 px
  root. The owner set the factor to 1.4, the 5.17 sizes (2026-12-05). With 1.6 the components
  would match Bootstrap 6.

## Not checked

* A running portal. The sizes come from the compiled skins and the built components on a static
  page, not from uPortal-start with Tomcat. The `.portal` wrapper class and the theme's portlet
  chrome may add rules that the static page doesn't have.
* DataTables' own CSS for the 5.17 Popular Portlets table and pagination, and the jQuery UI tabs
  of 5.17 search. The table only lists their text size.
* `up-session-timeout`, `up-search` and `up-background-preference` as built components. Their rows
  come from the same classes in a shadow root.
* Right-to-left, dark mode and the skins that uPortal-start includes besides Respondr.
* Firefox and WebKit. Only Chromium 1243 ran.
* The replay. The prototype changes only the components' CSS, which the replay doesn't compare.
