---
status: proposed
date: 2026-10-10
decision-makers: Christian Murphy
consulted: none yet
informed: none yet

---

# Keep Bootstrap as the theme framework and target Bootstrap 6

## Context and Problem Statement

uPortal bundled Bootstrap 5.3.9 as a webjar. The Respondr skin was written in SCSS, with a legacy
`common.less`, and adopters build custom skins from it with SCSS `@import`. In uPortal-webapp and
uPortal-portlets the markup uses Bootstrap's dropdown in 20 files, modal in 15, offcanvas in 7,
`data-bs-` attributes in 15, tooltip in 3, `btn-` classes in 48 and `form-control` in 22. Four skin
files use `@import`.

Bootstrap 6.0.0-alpha.1 was published on npm on 8 October 2026 (MIT, dist-tag `next`). Compared
with 5.3, Bootstrap's own migration guidance lists these changes:

* Modal becomes Dialog, a native `<dialog>` element without the `.modal-dialog` and
  `.modal-content` wrappers. Offcanvas becomes Drawer, and Dropdown becomes Menu without the
  `.dropdown` wrapper or `.dropdown-toggle`.
* `.btn-primary` becomes `btn-solid theme-primary`, and every variant moves to theme tokens.
  Responsive prefixes take the form `md:`, as in `.md:navbar-expand`.
* Utilities, font sizes and the spacer scale are renamed, and form validation uses
  `data-bs-validate`.
* The JavaScript is TypeScript, published as ES modules only, with Floating UI in place of Popper,
  and lifecycle methods return promises.
* The Sass uses modules only (`@use` and `@forward`), with renamed variables and functions.
* The CSS uses cascade layers: `colors`, `config`, `root`, `reboot`, `layout`, `content`, `forms`,
  `components`, `custom`, `helpers` and `utilities`. Skins belong in `custom`.

The new pages and web components (ADR 0012, ADR 0013) need a theme. Which version of which
framework should they use?

## Decision Drivers

* New UI code shouldn't be written against markup that is about to change.
* Adopters' skins should keep working, or have one clear migration.
* Bundled portlets from other repositories still emit Bootstrap 3 and 5 markup.
* Web components use shadow DOM, which page CSS doesn't reach.

## Considered Options

* Keep Bootstrap and target Bootstrap 6, pinned through its alpha and beta releases to GA
* Stay on Bootstrap 5.3 for 6.0

## Decision Outcome

Chosen option: "Keep Bootstrap and target Bootstrap 6, pinned through its alpha and beta releases
to GA", because new UI written for 6.0 would otherwise be rewritten for Bootstrap 6 soon after.

The plan:

1. New pages and web components use Bootstrap 6 markup from the start, with the alpha version
   pinned and upgraded on purpose through beta to GA.
2. The Respondr skin is plain CSS on Bootstrap 6's compiled CSS, without Sass. Its colors are CSS
   variables.
3. Existing JSP and XSL markup moves to Menu, Dialog, Drawer and Floating UI as ADR 0012 replaces
   those views. A focused markup change handles whatever remains.
4. A compatibility stylesheet maps the most used class names of Bootstrap 3 and 5 until each
   bundled portlet has Bootstrap 6 markup. Almost all of its rules are in the layers of Bootstrap.
5. Web components are styled through Bootstrap 6's CSS custom properties, which a skin sets on the
   element of a component, plus one shared constructable stylesheet. Light DOM was rejected, because the page's own
   rules would then apply too. At the time they were those of Bootstrap 5.

More details, from 1 January 2027:

* The page, the web components and the admin pages use the same version, now 6.0.0-alpha.2. It is the
  newest prerelease, and uPortal takes each newer one. 6.0 doesn't wait for Bootstrap's final release.
* uPortal uses only the CSS of Bootstrap 6. Its own menus and dialogs don't use the scripts of Bootstrap.
  For portlets with older markup the page keeps the scripts of Bootstrap 5.3.9, and the
  compatibility stylesheet covers what those scripts show.
* uPortal's own pages, dialogs and menus have the class names of Bootstrap 6. Only portlets need the
  compatibility stylesheet, and the tables of DataTables.
* Most rules of the skin are in no layer, so they win over those of Bootstrap.
* A skin in LESS or SCSS has to be changed to plain CSS. uPortal-start converts one in LESS.
* The header, page tabs and the borders and title bars of portlets keep their look. Forms, buttons and tables
  take the look of Bootstrap 6.
* On a computer in dark mode the pages have light colors. Dark colors can come later.
* Bootstrap 6 needs Chrome or Edge 138, Firefox 147 or Safari 26. The page tabs of the skin need
  Firefox 151, because of style queries.

### Consequences

* Good, because new UI is written once, for the version it will run on.
* Good, because Bootstrap's rules are in cascade layers, and those of a skin win without `!important`.
* Bad, because the alpha API can change. Bootstrap-specific markup is kept in Thymeleaf fragments
  and a small set of Lit base classes to limit the rework.
* Bad, because adopters have to move their custom skins from LESS or SCSS to CSS, and their own rules
  for uPortal's pages to other class names.
* Bad, because the compatibility stylesheet for older portlet markup is extra CSS to maintain.

### Confirmation

Vitest browser-mode tests check component styling inside shadow roots (ADR 0013). The visual specs
in uPortal-start (`tests/visual`) compare pictures of the key pages. When the skin moves, record new
pictures only for intended changes.

## Pros and Cons of the Options

### Keep Bootstrap and target Bootstrap 6, pinned through its alpha and beta releases to GA

* Good, because the new pages and components skip one migration.
* Good, because Bootstrap 6's native `<dialog>` and Floating UI replace older patterns.
* Bad, because uPortal tracks a prerelease for a while, and may be released on one.

### Stay on Bootstrap 5.3 for 6.0

* Good, because 5.3 is stable and already bundled.
* Bad, because the new UI would be migrated again when Bootstrap 6 is released.

## More Information

* Other CSS frameworks weren't compared. The decision was to keep Bootstrap.
* [Bootstrap on npm](https://www.npmjs.com/package/bootstrap),
  [Bootstrap source](https://github.com/twbs/bootstrap)
