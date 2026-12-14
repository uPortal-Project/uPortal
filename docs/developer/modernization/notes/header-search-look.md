# Handoff: header-search-look

## Report

The header search has the size and place it had in 5.17 again. The field is 34px tall with 14px
text and fills its column, and the button shows only its icon. It sits 48px down in the header. The branch is
`fix/header-search-look` in uPortal, from `feat/uportal-6` at `f3c9d7873`. The coordinator
opened it from the visual snapshot question of `fix/nightly-failures`. The owner has a board
question on it, with "restore the 5.17 size" recommended.

Open: the 10px root font size makes every web component render at 62.5 % of Bootstrap 6's size
(see below). That needs its own decision. The tab label shift and the footer link underlines on
the maximized page in the same snapshots have other causes, which the uPortal-start session
compares once this branch is in a build.

## Cause

The uPortal-start visual baselines were recorded on 2026-10-11 (uPortal-start `a7e963048` at
02:56 and `283f0b9ab` at 09:01 UTC), with the Search portlet in the header. uPortal-start
`e1f63ac71` made the header channel `<up-search-launcher>` on 2026-10-12 at 04:14 UTC (MOD-D18),
with uPortal `743adbaf9`, which added the component, and `8fba1236d`, which removed the portlet.
MOD-D42 decided the replacement for what search does. The LOG has no row about a new look.

5.17.9 renders `#webSearchContainer` (`searchLauncher.jsp`): an `.input-group` with the field
and `button#webSearchSubmit`. Respondr sizes it in `search.scss` (34px tall, 14px text, 6px 12px
padding, line height 1.42857) and hides the button's "Search" text in `header.scss`, so the
button shows the icon only. `header.scss` also sets `margin: 48px 0 8px`. The guest welcome page
in uPortal-start's replay fixture (`tests/replay/fixtures/5.17/crawl.json`) has this markup.

`<up-search-launcher>` renders `<up-search-box>` in its shadow root, so none of the 5.17 rules
reach it. It showed the "Search" text, was capped at 24rem and used Bootstrap 6's default tokens.
Those are in rem: `--btn-input-min-height` is 2.375rem and `--body-font-size` is 1rem. Respondr's
`common.scss` sets `html { font-size: 10px }`, and rem in a shadow root resolves against the
page's root element. So the box was 24px tall with 10px text. The uPortal-start session measured
about 24px and 11px in job 145724689470 (run 47535788504), against about 34px and 15px in the
baseline.

## Fix

* `<up-search-launcher>` sets Bootstrap 6's own `--btn-input-*` tokens (min height, padding, font
  size, line height) on its host in px, and passes them on to its box with `inherit`. The values
  are plain px, because a rem token on a 10px root gives 23.75px or 10px. Because they are tokens on the
  host, a skin sets other sizes with `up-search-launcher { --btn-input-min-height: 40px; }`. The
  component exposes no `::part`, and the README already themes components through tokens on the
  element.
* The launcher no longer caps its width, so it fills its column as the 5.17 field did.
* `<up-search-box>` takes a new `icon-button` attribute, which hides the button's "Search" text
  visually and keeps it as the button's name. The launcher sets it. The search channel's own box
  is unchanged.
* Respondr's `header.scss` applies the 5.17 offset (`margin: 48px 0 8px`, and `margin-top: 48px`
  from 576px up) to `up-search-launcher` as well as to `#webSearchContainer`.

The search icon is 1em, so it follows the button text: 14px in the header, as 5.17's
`fa-search`, and unchanged in the search channel. A review on a 10px root found it at 10px.

The button has the 5.17 colors again, a white button with a `#ccc` border and `#333` text. They
stay the same under the pointer, as 5.17's `!important` rules kept them. The launcher sets them on its host as
`--search-button-bg`, `--search-button-border-color` and `--search-button-color`, and the box
uses them for its icon-only button only, with the theme's colors when they aren't set. A skin
overrides them on the element like the sizes.

5.17's button had no accessible name: `display: none` on its only text took "Search" out of the
accessibility tree, and the icon is `aria-hidden`. This button keeps "Search" as its name.

## Evidence

`up-search.browser.test.ts`, "up-search-launcher in the page header" (Chromium):

| Test | Before | After |
| --- | --- | --- |
| has the size of the 5.17 header search | fails, 38px (Bootstrap's 2.375rem on the test page's 16px root) | passes |
| keeps that size, and an icon as large as its text, on the 10px root of Respondr | added after review: fails with the icon at 1rem (10px) | passes, the icon is 1em (14px) |
| fills the width of its column | fails, 384px (the 24rem cap) | passes |
| shows only the icon on its button, which keeps Search as its name | fails, the text is 43.5px wide | passes, axe clean |
| has the colors of the 5.17 header search button, also under the pointer | added after review: fails | passes |
| shows a focus ring on the field and the button from the keyboard | passes | passes |
| puts the button at the left of the field right to left | fails on the height | passes |
| takes other sizes from a skin (and, after review, a button color) | fails, 38px | passes |
| leaves the box of the search channel as it was | passes | passes |

Local runs: `vp check` passed. `npm run test` passed 50 files and 1542 tests, with the coverage
thresholds met, on Chromium revision 1243 through a symlink tree (Playwright 1.64 expects 1248).
stylelint reports the same 11 findings in `header.scss` as on the tip and none on the changed
lines. The proof in the portal is the Browsers: visual job of uPortal-start's Integration run on a
branch of the same name, or on `fix/nightly-failures` after a merge.

## The 10px root font size

The same cause applies to every web component, not only the search box. Bootstrap 6's spacers,
radii, control sizes and font sizes are rem, so in the portal each component renders at 62.5 % of
the size its tests see on a 16px root. The choices are to drop Respondr's 10px reset (every rem
rule in the skin then grows by 1.6), to scale the components' tokens by 1.6 on their hosts, or to
accept the smaller size. This branch leaves it for a decision.

## Proposed LOG rows

| ID | Row |
| --- | --- |
| MOD-I510 | The header search lost its 5.17 look when the Search portlet became `<up-search-launcher>` (uPortal `743adbaf9`, uPortal-start `e1f63ac71`). It was 24px tall with 10px text and a "Search" text button, capped at 24rem and near the top of the header, where 5.17 shows a 34px field with 14px text and an icon button across its column, 48px down. The LOG has no row about that change. The visual snapshots found it. **Fixed** (`fix(search)`): the launcher sets the 5.17 sizes as Bootstrap tokens a skin can override, the button shows only its icon in the 5.17 colors, and the skin's offset applies to the launcher. Tests in `up-search.browser.test.ts` fail before the fix |
| MOD-I511 | Respondr sets `html { font-size: 10px }`, and Bootstrap 6's tokens are rem. Every web component renders at 62.5 % of Bootstrap 6's size in the portal. The component tests run on a 16px root and don't see it. **Open**, for a decision between dropping the reset and scaling the components' tokens |
