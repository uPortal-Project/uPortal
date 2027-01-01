# Theme scripts and skins

This page is for developers who change the scripts of the Respondr theme, its stylesheets or the way
that the portal serves them. [Skinning uPortal](../../implement/frontend/SKINNING_UPORTAL.md) is
about making a skin, and [UPGRADING-6.0](../../UPGRADING-6.0.md) says what changed for sites.

## Building and serving the skin files

The build of `uPortal-webapp` makes the files in this order:

1. `assembleSkinCss` joins Bootstrap's compiled CSS and the files in
   `media/skins/respondr/common/css` into `defaultSkin.css`, and multiplies Bootstrap's `rem` lengths
   by 1.4. `defaultSkin-rtl.css` is the same file under the name that right-to-left locales load.
2. `aggregateRespondrSkins` joins and shortens the files that `skin.xml` lists. The name of each
   result is a hash of its content, such as `<hash>.aggr.min.js`.
3. `compressSkinFiles` writes a `.gz` beside the files that every page loads, and deletes a `.gz`
   whose file is gone.

The package `org.apereo.portal.utils.web.resource` (uPortal-utils-core) turns `skin.xml` into the
links of a page in the running portal. It is a copy of the classes that uPortal used from
resource-server 1.5.3, which has no Jakarta release. The model of `skin.xml` is generated in
`uPortal-io-jaxb`. It has an XJC run of its own, because the global bindings in uPortal's
`bindings.xjb` would rename its properties. The system property that turns aggregation off keeps its
old name (`org.jasig.resourceserver.utils.aggr.aggregated_theme`), since sites set it.
`CopiedResourceServerClassesTest` compares the copy with values that the original classes gave. The
original `resource-server-core` is still a tool of the build, for step 2.

### Why there are `.gz` files

Tomcat doesn't compress a file over 48 KB, because it sends such a file with `sendfile`.
`defaultSkin.css` has about 370 KB, and 53 KB as a `.gz`. uPortal's `web.xml` declares Tomcat's servlet
`default` again with `precompressed=true`, so the setting is in the same repository as the build
step. An embedded Tomcat 9 with 8 threads answered about 13,000 requests a second for
`defaultSkin.css`, as many as with the page cache in memory that 5.17 had.

Tomcat sends the `.gz` whenever there is one, with the `ETag` of the plain file. Code that writes a
skin file has to write its `.gz` again or delete it. uPortal-start's overlay does this with
`PrecompressedFiles` (in `buildSrc`) and checks the finished WAR. Its task `skinDeployFiles` only copies, so
a skin file that a site deleted stays in a running Tomcat until the next `tomcatDeploy`.

### How long browsers keep a file

The bean `CacheExpiresFilter` in `cacheContext.xml` has a map from paths to lifetimes, and the first
match counts. A year is safe only for a name that changes with the content. These are `*.aggr.min.*`
and `/webcomponents/assets/**`. Next come 0 for every other `.js` and `.css`, and only then `/rs/**`
with a year. A new entry for scripts or stylesheets goes above those with 0.

`PrecompressedSkinFilesTest` serves the built skin from an embedded Tomcat with the real servlet
declaration and the real map.

## Right-to-left pages

[UPGRADING-6.0](../../UPGRADING-6.0.md#respondr-reads-right-to-left-in-arabic-hebrew-persian-and-urdu)
says what a site sees. The parts are:

* `LocaleDirection` (uPortal-core) decides by the script of the locale, or else by its language.
* `LocaleTransformerConfigurationSource` gives the theme the parameter `USER_DIR` beside
  `USER_LANG`, and `respondr.xsl` writes it as `<html dir>`.
* `DynamicRespondrSkinViewController` links `<skinName>-rtl.css` for a right-to-left locale when the
  web application has that file, or else the skin itself.
* `tags.css` mirrors arrows, chevrons and similar icons under `[dir="rtl"]`. A new icon that points
  along the line needs an entry there.

Bootstrap 6 and Respondr's files have logical properties, such as `margin-inline-start`, so both
stylesheets are the same. The second name stays for skins that have a file of their own for these
locales. Transforms, gradients and the positions
of background images have no logical form. They multiply a length or an angle by `--up-direction`,
which is 1, or -1 under `[dir="rtl"]`.

uPortal has no message bundle for a right-to-left language. To test one, deploy uPortal-start with
`-PtestPortalLocales=ar_XB`, which adds a pseudo-locale to `portal_locales`, and run
`tests/ux/i18n/rtl-theme.spec.ts`. The spec compares the page in `en-US` and in `ar-XB`. Without the
property its tests skip. The header and the columns use flex layout and mirror from `dir` alone. The
title bars of portlets need the logical properties, so look at those first. axe can't judge the
contrast on this page because of the background image.

## The stylesheet of Respondr

The skin is plain CSS with native nesting. `npm run lint-css` checks it, and `skin-css.test.js`
finds variables that no file sets, images that don't exist and files that the build doesn't know.

* **Order.** The list `skinCssFiles` in `uPortal-webapp/build.gradle` is the order in the finished
  file. A new file needs an entry there.
* **Addresses of images** are relative to the finished file in `media/skins/respondr`, not to the
  file they are written in.
* **Variables** are in `variables.css` and start with `--up-`. A misspelled value next to `var()`
  isn't ignored like other mistakes. The browser takes the property away instead, and also what an
  earlier rule gave it.
* **Shades** are `color-mix()` in HSL with `none` for hue and saturation, which changes only the
  lightness. In the default colors they are the shades that Sass made with `lighten()` and
  `darken()`. Chrome reports such a gray as `hsl(none ...)` in `getComputedStyle()`.
* **Tabs or menu.** `navigation.css` has two style queries. The class from `USE_TABS_SIZE` sets
  `--up-nav` from its width on, and the queries read it. An element can't query itself. That is
  why the rules of `.row-offcanvas` are in the media queries.
* **Headings.** A rule for `h1` to `h6` also names the class, such as `.h1`. The name of the portal
  in the page header is a `<div class="h1">`.
* **Layers.** Bootstrap 6 is in cascade layers and the skin isn't, so each rule of the skin comes before
  Bootstrap's, even with a less specific selector. A rule such as `.btn` or `a` in the skin then also
  takes away Bootstrap's colors for a selected or disabled button. Put a rule for an element or a
  class of Bootstrap into one of Bootstrap's layers, as `tags.css` does for links, or set a variable
  of Bootstrap. The rules of portlets are in no layer either.
* **Bootstrap's variables** start with `--bs-`. `common.css` sets the ones that differ from
  Bootstrap's own, for links and for enough contrast, and turns off its dark colors.
* **Sizes.** The page has a root font size of 10px, and its text has 14px. The build multiplies
  Bootstrap's `rem` lengths by 1.4, so that `1rem` of Bootstrap is 14px. `--up-rem-scale` tells the
  web components the same number.

### A newer version of Bootstrap

The version is in `gradle.properties` (`bootstrapVersion`) and in `package.json` of
`uPortal-webcomponents`. Keep them equal. Bootstrap 6 is a prerelease, so names can still change:

1. Look for classes and variables that are gone, in the files of the skin, `old-class-names.css` and
   the markup of uPortal.
2. Measure the contrast of the colors that `common.css` sets, and remove a line that isn't needed any
   more. The web components have the same lines in `bootstrap.scss`.
3. Run `old-class-names.spec.ts`, the layout tests and the accessibility tests of uPortal-start.

### Class names of older Bootstrap versions

`old-class-names.css` has the class names of Bootstrap 3 and 5 that portlets use and Bootstrap 6
doesn't have, such as `col-md-6`, `btn-primary`, `alert-danger`, `label`, `panel` and `modal`. uPortal's
own markup doesn't use them, and `skin-css.test.js` checks that. Only the tables of DataTables still
need them: its version for Bootstrap 5 writes names such as `form-select`. The file gives
them the look of Bootstrap 6 with Bootstrap's own variables, and not the look that they had. Each
rule is in the layer where Bootstrap would have it, if Bootstrap has a layer for it.

Some names exist in both versions with another meaning. The file deals with these:

* `.radio` is the round input in Bootstrap 6 and was the block around it. The rule names `div.radio`.
* `.alert` is a flex box in Bootstrap 6. With a class such as `alert-danger` it stays a block, because
  older alerts have running text with links in them.
* `.collapse` takes the height away as well in Bootstrap 6, and changes it slowly. A script that shows
  the part with a style would leave it empty, and Bootstrap 5's script moves it already. Bootstrap has
  its rules for `.collapse` and `.fade` in no layer, so those for `.collapse` in the file aren't in
  one either.
* `.form-group` is a grid of `.form-field` elements in Bootstrap 6. Without such an element it is a
  block, as before.
* `.btn-check` is on the label in Bootstrap 6 and was on the input.
* `.breadcrumb-item` has no sign between two items in Bootstrap 6, which has an element for that.
* `.hidden` and `.hide` have `!important` again, because a portlet's own rule would win. `.d-none` has
  it too, in `common.css`.

The numbers of the spacing classes changed as well. `mb-3` was 10px and is now 7px. The file
leaves these alone, because new markup has the same names.

## Skins of uPortal 5

uPortal-start's task `skinConvertLess` turns a LESS skin into plain CSS. The converter is in its
`etc/skin/converter`. It compares the variables with those of Respondr 5.17.2 and writes the changed ones with
the prefix `--up-`. If you rename a variable of the skin, add the old name to the converter.

## Menus and dialogs

The theme's own menus and dialogs don't use the scripts of Bootstrap. The page still loads those, for
portlets.

* **Menus** (`modern-menus.js`). The toggle has `data-up-menu` and `aria-expanded`, and its menu is the
  `.menu` beside it. The arrow keys go through the entries.
* **Dialogs** (`modern-dialogs.js`). A dialog is a `<dialog class="dialog up-dialog">`. An element with
  `data-up-dialog="<id>"` opens it, and a button with `data-up-close` closes it. A script can use
  `up.dialog.open(dialog, opener)` and `up.dialog.close(dialog)`. With `data-up-static`, a click beside
  the window doesn't close it.
* A dialog gets the event `up:open` with the opener in `event.detail`, and the browser's `close`.
* The browser draws an open dialog over the page. A message that is appended to `<body>` is
  behind it and can't be used, so append it to the dialog.
* `portal-analytics.js` still sets up the menus of portlets that have Bootstrap's markup.
* Bootstrap 6 has a class `menu` for a closed menu. Don't use the name for anything else.

## Links and the settings window of a portlet in a region

A portlet in a region doesn't have a title bar. Its links, such as Configure, are a list
`.hover-chrome` over its corner (`regions.xsl` and `regions.css`). The list shows under the pointer
or when a link has the focus. On a phone, a tap on the portlet shows it.

At other times the list is clipped and transparent. It must not get `display: none`, because Tab
skips such a link. The script in `regions.xsl` still writes `display: none` into the element after
the pointer has left. `regions.css` overrules that with `!important`, which has to stay.

Configure and "Manage This Skin" open the settings in a window over the page. The script is
`modern-config-lightbox.js`, and it takes any element with `data-lightbox-url`, also in the shadow
root of an admin page.

* The script loads the form with `innerHTML`, and a browser doesn't run scripts that arrive that
  way. The window then runs those of `type="module"`, such as the one that puts the HTML editor
  in. One that is written in the form runs each time the form is opened. One with `src` runs only
  the first time, because a browser runs a module file once per page. Scripts without `async` run
  in their order, with one exception: in Firefox, a script without `src` that imports a file can
  run after the scripts that follow it. Listeners that a script adds to `document` or `window` add
  up with each opening. A settings form has to work without its other scripts, with real submit
  buttons and links. The window closes itself for a `button[type="button"].cancelButton`. The
  settings of Google Analytics are built by a script and don't work in this window. They do on the
  portlet's own page. The window loads only pages of the portal's own site. For any other address
  the browser follows the link.
* The window is one of the theme's dialogs, so the page behind it can't be used while it is open.
* After closing, the focus returns to the link. If the link is hidden or gone, it goes to the
  portlet around it.

For skins: the X of a window has the color of `.dialog-header`. A skin that colors only
`.dialog-title` has to color `.dialog-header` too. The window is up to 1000px wide (`content.css`).

The tests are `config-window.spec.ts` and `configure-link.spec.ts` in uPortal-start's
`tests/ux/portlets`.

## The Customize panel

`modern-portal-gallery.js` and `modern-portlet-browser.js` are the panel, and
`modern-layout-draggable-manager.js` is its drag and drop.

* The texts come from `gallery.jsp` and from the messages in `respondr.xsl`. The URLs come from what
  the theme passes to `LayoutPreferences`. Don't write words or `/uPortal` paths into the scripts.
  The ones in the default options are only a fallback.
* Set a text with `textContent`, so that a quote or an angle bracket in it shows as it is.
* The drag code takes only the panel's own portlets. `PortletReorderer` in
  `modern-layout-preferences.js` moves the portlets on the page.
* A dropped portlet is saved before the next portlet or at the end of the column. The portal refuses
  a place after a locked portlet.

The arrows that page through the portlets don't have a name for screen readers yet.
`modern-entity-selector.js`, which the skin still loads, has a fixed `/uPortal` path for PAGS
groups.

uPortal-start's `tests/ux/smoke/customize-layout.spec.ts` changes a real layout with the panel.

## Unit tests of the scripts

`npm run test-js` runs Vitest with jsdom. The configuration is `uPortal-webapp/vitest.config.mjs`,
and the tests are in `uPortal-webapp/src/test/javascript`. The theme's scripts are plain scripts,
not modules. `loadThemeScripts(name, ...)` in `theme-scripts.js` runs them on `window`, as the page
does.

These tests also cover what the browser tests leave out: `customize-panel.test.js` has a portal at
another path than `/uPortal`.

`renovate.json` holds jsdom below version 30, which needs Node 24.15. The build has the version in
`nodejsVersion`. Vitest has the same version as in the web components, and both move together. None
of these tools is in the WAR.

## Dynamic Respondr Skin

The portlet `DynamicRespondrSkin` is in a region of every page and links the skin's stylesheet. Its
settings (`skinConfig.jsp`) choose the skin and, with `PREFdynamicSkinEnabled`, six colors.

The portlet writes the colors into the page's head as CSS variables, such as `--up-color1`, after the
link to the skin. It stores them only in its preferences.

* The skin makes the shades from the six colors in `variables.css`, so the portlet doesn't know them.
* `text-on-colors.css` makes the text on the colors black or white. The variable `--up-text-on-colors` turns the
  file on, and the portlet writes it beside the colors. Each state of a page tab has a background of its own, so it
  has a rule of its own there. A new part of the page with one of the colors behind its text needs a line in this
  file. `dynamic-skin.spec.ts` measures the contrast, because axe doesn't judge the text of the page tabs.
* `SkinColors` looks after the text of the footer, which is a color of its own. The text stays if its
  contrast is enough, and is white or black otherwise. For the links, the form only shows a warning.
* The head of the page has the skin and the colors in `CONFIG` mode too. The form shows the colors by a
  CSS rule, because the settings window doesn't run its script.
* Don't link to the settings in the maximized state. The portlet of the page is then on it twice, with two forms.
  Use the window for settings, as `skinBody.jsp` does.
* The page gets only values that match `#rgb` or `#rrggbb`. The controllers check them when they store
  them and when they read them.

A leftover of Bootstrap 3 is `glyphicon` in `content.xsl`.
