# Plan for a new accessibility report

The [report from 2017](../VPAT-2.0.odt) uses VPAT 2.0 for uPortal 5.0. Its page templates and many
portlets are gone. This page says what a report for uPortal 6 needs. It doesn't rate any criterion.

## Template and standards

* The Information Technology Industry Council (ITI) lists VPAT 2.5Rev of April 2025 as the current
  template. It has [four editions](https://www.itic.org/policy/accessibility/vpat): 508, EU, WCAG and
  INT, which joins the other three. Use INT if European universities should be able to use the report. Look for a newer
  template before you start.
* The template has the criteria of [WCAG 2.2](https://www.w3.org/TR/WCAG22/). Levels A and AA have 55
  criteria. The report of 2017 used WCAG 2.0.
* A finished template is an Accessibility Conformance Report. It has the version, the date, the
  pages and the ways of testing. Do it again for a release that changes the theme or the pages.

## What automated tests cover today

| Test | What it checks | When it runs |
| --- | --- | --- |
| uPortal-start `tests/a11y/key-pages.a11y.ts` | 32 pages with the axe-core rules for WCAG 2.1 A and AA. A new violation fails the test | In the nightly set, job `Browsers: a11y` of `integration.yml` |
| uPortal `uPortal-webcomponents/src/components/*/*.browser.test.ts` | axe-core with the WCAG 2.2 A and AA rules on each web component | Each push to `master` and each pull request, `CI.yml` |
| uPortal-start `tests/layout` | Overflow and overlap at widths from 320 to 1920 pixels | With the browser tests |
| Specs in uPortal-start `tests/ux` that use the keyboard | Some keyboard use of menus, dialogs, favorites, search and the session timeout | With the browser tests |
| uPortal-start `tests/ux/i18n/rtl-theme.spec.ts` | The page from right to left | With the browser tests |

In December 2026 all 32 pages passed on the code of 6.0. "Passed" means no violation outside the
recorded list, `tests/a11y/baseline.ts`. That list has missing names of a select on the administrator's
home page, from a content menu, and of inputs of the Calendar portlet on three home pages. The
report has to state them, or the portlets have to be fixed first.

An axe rule finds only some faults of a criterion. 19 of the 55 criteria have at least one rule in the
page suite. A person has to finish each of them.

| Criterion | Level | axe rules in the suite |
| --- | --- | --- |
| 1.1.1 Non-text Content | A | 7 |
| 1.2.2 Captions (Prerecorded) | A | 1 |
| 1.3.1 Info and Relationships | A | 9 |
| 1.3.5 Identify Input Purpose | AA | 1 |
| 1.4.1 Use of Color | A | 1 |
| 1.4.2 Audio Control | A | 1 |
| 1.4.3 Contrast (Minimum) | AA | 1 |
| 1.4.4 Resize Text | AA | 1 |
| 1.4.12 Text Spacing | AA | 1 |
| 2.1.1 Keyboard | A | 3 |
| 2.2.1 Timing Adjustable | A | 1 |
| 2.2.2 Pause, Stop, Hide | A | 2 |
| 2.4.1 Bypass Blocks | A | 1 |
| 2.4.2 Page Titled | A | 1 |
| 2.4.4 Link Purpose (In Context) | A | 2 |
| 3.1.1 Language of Page | A | 3 |
| 3.1.2 Language of Parts | AA | 1 |
| 3.3.2 Labels or Instructions | A | 1 |
| 4.1.2 Name, Role, Value | A | 28 |

## What only a person can check

36 criteria have no rule in the page suite.

<!-- 2.3.1 has its official name, which starts with a number -->
<!-- vale ai-tells.CataphoricForecasting = NO -->

| Criterion | Level | How to check |
| --- | --- | --- |
| 1.2.1 Audio-only and Video-only (Prerecorded) | A | No media in the standard pages. Check announcements and content of the site |
| 1.2.3 Audio Description or Media Alternative (Prerecorded) | A | No media in the standard pages. Check announcements and content of the site |
| 1.2.4 Captions (Live) | AA | No media in the standard pages. Check announcements and content of the site |
| 1.2.5 Audio Description (Prerecorded) | AA | No media in the standard pages. Check announcements and content of the site |
| 1.3.2 Meaningful Sequence | A | Read the page with a screen reader |
| 1.3.3 Sensory Characteristics | A | Read the instructions |
| 1.3.4 Orientation | AA | Turn a phone |
| 1.4.5 Images of Text | AA | Look at the skin and icons |
| 1.4.10 Reflow | AA | 320 pixels wide. `tests/layout` in uPortal-start measures overflow on some pages |
| 1.4.11 Non-text Contrast | AA | Measure borders, icons and focus rings |
| 1.4.13 Content on Hover or Focus | AA | Tooltips and menus |
| 2.1.2 No Keyboard Trap | A | Keyboard only, in menus, dialogs and editors |
| 2.1.4 Character Key Shortcuts | A | Look for shortcuts of one key |
| 2.3.1 Three Flashes or Below Threshold | A | Look for flashing |
| 2.4.3 Focus Order | A | Keyboard only |
| 2.4.5 Multiple Ways | AA | Tabs, search and links to a portlet |
| 2.4.6 Headings and Labels | AA | Read headings and labels |
| 2.4.7 Focus Visible | AA | Keyboard only |
| 2.4.11 Focus Not Obscured (Minimum) (new in 2.2) | AA | Keyboard only, with a sticky header |
| 2.5.1 Pointer Gestures | A | Touch |
| 2.5.2 Pointer Cancellation | A | Mouse and touch |
| 2.5.3 Label in Name | A | Speech input. The axe rule is experimental and off |
| 2.5.4 Motion Actuation | A | No use of motion is known. Check |
| 2.5.7 Dragging Movements (new in 2.2) | AA | Moving portlets and tabs needs a way without dragging |
| 2.5.8 Target Size (Minimum) (new in 2.2) | AA | The component tests check it. The page suite does not |
| 3.2.1 On Focus | A | Keyboard only |
| 3.2.2 On Input | A | Change each select and checkbox |
| 3.2.3 Consistent Navigation | AA | Compare pages |
| 3.2.4 Consistent Identification | AA | Compare pages |
| 3.2.6 Consistent Help (new in 2.2) | A | Compare where help is |
| 3.3.1 Error Identification | A | Send each form with errors |
| 3.3.3 Error Suggestion | AA | Send each form with errors |
| 3.3.4 Error Prevention (Legal, Financial, Data) | AA | Deleting a user, resetting a layout |
| 3.3.7 Redundant Entry (new in 2.2) | A | Forms with steps, such as adding a tenant |
| 3.3.8 Accessible Authentication (Minimum) (new in 2.2) | AA | Sign-in and password reset with a password manager |
| 4.1.3 Status Messages | AA | Screen reader, after saving or a search |

<!-- vale ai-tells.CataphoricForecasting = YES -->

## Pages

The standard is about full pages and complete tasks, so test tasks from start to end.

| Pages or task | Automated | Person |
| --- | --- | --- |
| Guest page, home page of a student, a faculty member and a staff member | Yes | Yes |
| Sign-in form with a wrong password, sign-out | No | Yes |
| Forgot Password and the reset form | No | Yes |
| A portlet in a full page, and its options menu | Yes, without the menu | Yes |
| Search, with results and without | Component only | Yes |
| Changing the layout: add, move, rename and remove tabs and portlets | No | Yes |
| Portlet gallery and marketplace, with a rating | No | Yes |
| Favorites, language, background, Reset My Layout, account form | Component only | Yes |
| Session timeout warning | Component only | Yes |
| Phone menu | No | Yes |
| Administration pages: users, groups, permissions, portlets, fragments, tenants, translations, caches | First pages and some forms | One full task on each |
| Statistics with charts and tables | No | Yes |
| Error page and a page without permission | No | Yes |
| Bundled portlets, such as Announcements, Bookmarks, Calendar, Feedback, News, Notifications and Simple Content | On the home pages only | Yes, or name them as outside the report |

## People and tools

* A person who works with a keyboard only, on a desktop browser.
* NVDA with Firefox or Chrome on Windows, and VoiceOver with Safari on macOS and iOS. Add TalkBack on Android
  if the report covers phones.
* Zoom to 200% and 400%, changed text spacing, high contrast on Windows, and the dark mode.
* At least one tester who uses a screen reader every day. Someone who only tries one misses faults.

## Steps

1. The maintainers choose the pages and whether the bundled portlets are part of the report.
2. Run the automated tests on the release candidate and save the results with the run's address.
3. People test the pages above and write each fault with page, criterion and steps.
4. Fix what blocks a task. Record the other faults.
5. Fill in the template with a remark for each criterion that says which test or person
   showed it.
6. A second person reads the report. Publish it with the release and remove the one of 2017 from the
   list of current reports.

The words for the levels are in the template. "Supports" needs a check by a person for each
criterion, even when axe finds nothing.

## Later releases

Point the report at the CI run of the release. Useful additions to the tests, for the maintainers
to decide: the WCAG 2.2 rules in the page suite, and the pages above that have "No".

The university's own skin, content and portlets aren't covered by the project's report. A
university needs its own check of those.
