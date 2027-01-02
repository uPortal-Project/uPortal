# Web Components in uPortal

uPortal 6 replaces its own portlets with REST APIs and web components (decisions MOD-D18 to
MOD-D22 in the [change register](../change-register.md)). This page is for developers who write
or change such a component. It describes the parts that every conversion builds on:

* the **Web Component channel type**, which places a custom element on a portal page without the
  portlet container;
* the **`uPortal-webcomponents` workspace**, where the components are written (Lit and
  TypeScript), styled (Bootstrap 6), tested (Vitest) and built (Vite+).

## The Web Component channel type

A web-component channel is an ordinary portlet definition, so it is published, permissioned,
placed in layouts and fragments, favorited and searched like any other channel. Its portlet type
is **Web Component** (`/org/apereo/portal/portlets/webcomponent/WebComponent.cpd.xml`), whose
descriptor is the framework portlet `WebComponent`. The portal recognizes the channel by that
descriptor and renders it itself.

### Publishing parameters

| Parameter | Required | Meaning |
| --- | --- | --- |
| `webComponent.tagName` | yes | The custom element, such as `up-favorites`. It must contain a hyphen. |
| `webComponent.moduleUrl` | yes | The ES module that defines the element. This is the name of a module bundled with uPortal (`up-favorites`), an absolute `http(s)` URL or a path from `/`. |
| `webComponent.attributes` | no | Static attributes, one `attribute-name=value` per line. |
| `webComponent.preferenceAttributes` | no | Portlet preferences passed as attributes, one `attribute-name=preferenceName` per line. The value that the user saved replaces the one on the definition. Several values are passed as a JSON array. |

Invalid parameters (a tag without a hyphen, a `javascript:` URL, an `on*` event-handler
attribute, an attribute the portal sets itself) make the channel fail with the usual channel
error rather than emit unsafe markup. All values are HTML-escaped.

A portlet-definition file for such a channel looks like this:

```xml
<portlet-definition ...>
    <title>Favorites</title>
    <name>Favorites</name>
    <fname>favorites</fname>
    <type>Web Component</type>
    <timeout>50000</timeout>
    <portlet-descriptor>
        <ns2:isFramework>true</ns2:isFramework>
        <ns2:portletName>WebComponent</ns2:portletName>
    </portlet-descriptor>
    ...
    <parameter>
        <name>webComponent.tagName</name>
        <value>up-favorites</value>
    </parameter>
    <parameter>
        <name>webComponent.moduleUrl</name>
        <value>up-favorites</value>
    </parameter>
</portlet-definition>
```

### Where it plugs in

The rendering pipeline is unchanged, and no XSL changed. For every `channel` element of the
layout, `PortletRenderingInitiationStAXComponent` asks the `IPortletExecutionManager` to start
the channel's render, and the theme leaves placeholders for the channel's title and content.
`PortletRenderingIncorporationComponent` later replaces each placeholder, in page order, with
what the execution manager returns.

The execution manager creates its render workers through `IPortletWorkerFactory`. For a
web-component channel `PortletWorkerFactoryImpl` returns a `PortalChannelRenderExecutionWorker`
instead of a worker that calls the portlet container. That worker:

* does nothing when submitted, and renders on the request thread the first time the execution
  manager asks for its title or output, so channels render in page order;
* gets its markup from `WebComponentChannelRenderer`;
* doesn't report a title, a new-item count or an external link. The theme shows the definition's
  title.

Everything else stays as it is for portlets: the theme's chrome (title bar and options menu), the
maximized and minimized states, focus with `/p/<fname>`, lifecycle states (a channel in maintenance
shows the maintenance message), the error portlet when a channel fails, and the JSON and REST views
of a channel's output.

`WEB-INF/portlet.xml` declares the `WebComponent` portlet only because the portal's window and
entity registries key every channel on a portlet descriptor, and the container needs a class for
each descriptor. Its class, `WebComponentPortlet`, has an empty render method that the portal never
calls.

### Attributes of the element

`WebComponentChannelRenderer` emits the module script and the element:

```html
<script type="module" src="/uPortal/webcomponents/assets/up-favorites-D3mQx1aA.js"></script>
<up-favorites locale="en-US" window-state="normal" context-path="/uPortal" fname="favorites"
              csrf-header="X-CSRF-TOKEN" csrf-token="..."></up-favorites>
```

| Attribute | Value |
| --- | --- |
| `locale` | The user's locale as a BCP 47 tag, the same locale the theme renders the page in. |
| `window-state` | `normal`, `maximized`, `detached` or `exclusive`. |
| `context-path` | The portal's context path, the base for its REST APIs. |
| `fname` | The channel's functional name. |
| `csrf-header`, `csrf-token` | Spring Security's CSRF header name and token, to send with unsafe requests. |

The channel's own attributes follow. The portal does not pass the user's identity or
attributes: components ask the REST APIs, which know the user from the session.

### Calling uPortal's REST APIs as the user

A component on a portal page calls the REST APIs on the same origin. The browser sends the
user's session cookie, and the request runs as that user. For unsafe methods (POST, PUT, PATCH,
DELETE) it also sends the CSRF token from its `csrf-header`/`csrf-token` attributes; the base
library's API client does both.

The OIDC userinfo endpoint, `/uPortal/api/v5-1/userinfo`, serves the other case. It returns a
signed ID token (a JWT) for the current user. A component that calls a service on another origin
(a microservice, a Soffit) fetches that token from the portal and sends it to the service as
`Authorization: Bearer <token>`. The service checks the signature with the portal's key. The
portal's own APIs accept the same bearer token, which lets clients that are not portal pages
(uPortal-home, a mobile app) call them. Such requests have the token in
place of a cookie, and don't need a CSRF token.

### Module scripts

A module bundled with uPortal is named in `webComponent.moduleUrl` by its entry name, such as
`up-favorites`. The build gives every file a content hash (`up-favorites-D3mQx1aA.js`) and
writes `/webcomponents/manifest.json` (Vite's build manifest); `WebComponentModuleResolver` reads
the manifest once and maps the name to the current file. A new build changes the URL, so the
files can be cached for a year (see `cacheContext.xml`). Absolute URLs and paths are used as
they are. Whoever hosts such a module handles its caching.

The renderer emits a module's script only for the first channel in a request that uses it, so a
module loads once per page however many times its channel is placed. The browser would run a
module only once anyway. This keeps duplicate script tags out of the page.

### Window states, portlet modes and other portlet concepts

| Portlet concept | Web Component channel |
| --- | --- |
| Normal and maximized window states | Rendered; the element's `window-state` attribute says which, so it can show more when maximized. |
| Detached | Rendered like maximized, with `window-state="detached"`. |
| Exclusive | The element and its module script are the whole response. |
| Minimized | The channel's output is empty, as for a portlet that honors the minimized state. The theme still shows the title bar. |
| Edit, help, about and config modes | These modes aren't supported. The channel renders the same element in every mode. The type's publishing definition doesn't have the parameters `editable`, `hasHelp` and `hasAbout`, and the theme leaves out their menu items. Editing happens inside the component (the Favorites component reorders and removes in place). Help and about become links or text in the component. Configuration is the publishing parameters and preferences. |
| Portlet preferences | Read-only, passed as attributes through `webComponent.preferenceAttributes`. A component that lets users change settings needs a REST API that stores them. |
| Actions, events, resource URLs, render parameters | Components call REST APIs instead. A portlet URL that targets the channel reaches `WebComponentPortlet`, which does nothing. |
| Portlet title, new-item count, external link | Only the definition's title is shown. |
| Portlet caching | The portal doesn't cache the markup, which is a few hundred bytes and differs per user (CSRF token). |
| `RENDER_HEADERS` | Not used: the module script is emitted with the element. |

### Limits of rendering without XSL

* The module script is in the body, next to the first element that needs it, not in the
  page's `<head>`. Module scripts are deferred, so this only delays the start of the download a
  little.
* Each element has the CSRF token in its own attributes. Respondr pages also put it in `_csrf`
  and `_csrf_header` meta tags for the portal's own scripts (`up.csrfHeaders()`), but a
  component reads its attributes, which are set wherever the channel renders.
* Channel output delivered as an HTML fragment that a client inserts with `innerHTML` (for
  example the portlet-content REST API) does not run its `<script>`. Such clients must load the
  module themselves.

## The `uPortal-webcomponents` workspace

All of uPortal's web components live in one npm workspace, which is also a Gradle subproject of
uPortal, so they are versioned, built and released together with the REST APIs they call.

```text
uPortal-webcomponents/
  build.gradle            Gradle tasks that run the npm scripts
  package.json            exact versions; package-lock.json pins the rest
  .npmrc                  no install scripts, exact versions, engine check
  tsconfig.json           strict TypeScript for the browser
  vite.config.ts          Vite+ config: build, Vitest projects, lint, format
  src/lib/                the base library every component uses
  src/state/              ActorController: XState actors in Lit elements
  src/components/<tag>/   one directory per component; <tag>.ts is its entry
  src/test-support/       test helpers (fetch stub, fixtures, axe)
```

A separate subproject, rather than a directory of `uPortal-webapp`, keeps the JavaScript
toolchain out of the webapp's build: the workspace has its own lockfile and `node_modules`, its
tasks are up to date unless its own files change, and `./gradlew :uPortal-webcomponents:check`
checks it alone. Its jar is a webjar (the modules under `META-INF/resources/webcomponents`);
`uPortal-webapp` unpacks it into the war, so the modules are served from `/uPortal/webcomponents/`
whatever the servlet container's jar scanning settings.

Libraries that several components use go into shared chunks (`output.codeSplitting.groups` in
`vite.config.ts`): XState in `assets/xstate-<hash>.js`, and Lit with the base library and the
shared stylesheet in `assets/shared-<hash>.js`. Each component's entry imports them, so a page
loads them once however many components it shows.

### Toolchain and Gradle tasks

The workspace is built with [Vite+](https://viteplus.dev) (`vp`), which bundles Vite, Vitest,
Oxlint, Oxfmt and Rolldown. `vite-plus` is an exact-version devDependency; it is never installed
globally with `curl | bash`. Node comes from the node-gradle plugin (`nodejsVersion` in
`gradle.properties`), like the rest of the build, and `npm ci` installs exactly what
`package-lock.json` pins.

| Gradle task | npm script | Part of |
| --- | --- | --- |
| `vpCheck` | `vp check`, which checks the types, the formatting (Oxfmt) and lint (Oxlint, where a warning fails) | `check` |
| `vpTest` | `vp test run --coverage`: unit and browser tests with coverage thresholds | `test`, so `check` and `build` |
| `vpBuild` | `vp build`: ES modules with content-hashed names, and `manifest.json` | `jar`, so `build` and `install` |
| `installChromium` | `playwright install chromium` (with system libraries on Linux CI) | CI only |

The configuration is plain `vite.config.ts` through `defineConfig` from `vite-plus`, with the
Vitest settings in its `test` block, so the workspace could fall back to plain Vite and Vitest by
changing the imports.

For day-to-day work, use the Node that Gradle downloaded, or any Node that `package.json`'s
`engines` accepts. The file `.node-version` at the root of the repository has the major version for your
shell. Gradle doesn't read it. A version manager can:

* [fnm](https://github.com/Schniz/fnm) (recommended): add `eval "$(fnm env --use-on-cd --shell bash)"`
  to your `.bashrc` and open a new shell. Its readme has the line for other shells. Run `fnm install` at
  the root once. fnm then switches to that version when you enter the directory.
* [mise](https://mise.jdx.dev/): it has to be activated in your shell, and it doesn't read
  `.node-version` until you run `mise settings add idiomatic_version_file_enable_tools node` once. Then
  run `mise install` at the root.

Then:

```sh
cd uPortal-webcomponents
npm ci
npx vp check --fix        # format and lint
npx vp test watch         # tests in watch mode
npx vp build
```

The browser tests need the Chromium build that the pinned Playwright expects. Run
`./gradlew :uPortal-webcomponents:installChromium` once, or point `PLAYWRIGHT_BROWSERS_PATH` at
an existing install of that revision. A build without Chromium passes `-PskipWebComponentTests`,
which leaves `vpTest` out; the unit and browser tests share one coverage threshold, so they run
together or not at all. CI runs them in one cell, Linux with Temurin 21, and the other cells pass
the property.

### The base library (`src/lib`)

* **`UpElement`** (`up-element.ts`): the base class. It declares the context attributes the
  channel renderer sets (`locale`, `window-state`, `context-path`, `fname`, `csrf-header`,
  `csrf-token`) as reflected properties, adopts the shared Bootstrap stylesheet, and offers
  `this.api` (an `ApiClient` set up from those attributes), `this.msg(key, ...args)` and
  `this.emit(name, detail)`. A component lists its messages, with English defaults, by
  overriding `defaultMessages`.
* **`ApiClient`** (`api-client.ts`): same-origin `fetch` with the session cookie, JSON in and
  out, the CSRF header on unsafe methods, and one error type, `ApiError`, whose `kind` is
  `unauthorized` (401), `forbidden` (403), `not-found` (404), `conflict` (409), `server` (5xx),
  `http` (other statuses), `network` (no response) or `malformed` (not JSON, or a body the
  component's validator refuses). Each component has validators for the bodies it reads.
* **Messages** (`i18n.ts`): a component renders its English defaults at once, then loads the
  same keys in the user's locale from `GET /api/v6-0/messages`, which reads the portal's message
  source: `Messages.properties`, its translations, and messages edited in the portal. One request
  per locale and set of keys serves every instance on the page; if it fails, the defaults stay.
  Keys follow `Messages.properties`, and placeholders are `{0}`, `{1}`, … Numbers and dates
  passed as arguments are formatted for the locale with `Intl.NumberFormat` and
  `Intl.DateTimeFormat`. A message with a count is a plural family (`key.one`, `key.other`),
  read with `this.msgPlural(key, count, ...args)` (see "Adding a language").
* **Language and direction**: the element sets `lang` and `dir` on its host from its locale,
  so a right-to-left locale lays it out right to left.
* **Keys and input methods** (`keyboard.ts`): wrap a keydown handler in `ignoreComposing`, so the
  keys a Chinese, Japanese or Korean input method uses (Enter, the arrows) do not act on the
  page while it composes.
* **Translations**: each key in a component's `messages.ts` has English, Spanish and
  French text in `Messages.properties`, `Messages_es.properties` and `Messages_fr.properties`
  (uPortal-webapp, `properties/i18n`), added in the same commit as the key. The portal formats
  every message with `MessageFormat`, so an apostrophe is written twice (`l''élément`) and the
  placeholders stay as in English. The bundles are read as UTF-8, and accented
  letters can be written as they are. `src/lib/translations.unit.test.ts` fails when a key is
  missing from one of the three, when the Spanish or French text is the English text, or when
  its placeholders differ or it has an apostrophe that is not doubled. A word that is the same
  in both languages goes in that test's `SAME_AS_ENGLISH` list, with the reason.
* **Events** (`events.ts`): components report what happened with `CustomEvent`s named
  `up-<subject>-<past-tense verb>`, such as `up-favorite-removed`. They bubble, are composed
  (they leave the shadow root) and are not cancelable; `detail` is plain data.

### Bootstrap 6 and shadow DOM

Components render into a shadow root, so neither the portal's skin nor
legacy CSS leaks into them, and Bootstrap's CSS does not reach in either. Each component
adopts **one shared constructable stylesheet**: `src/lib/styles/bootstrap.scss`
compiles the parts of Bootstrap 6 that the components use (root and color tokens, reboot,
buttons, close button, form controls, input groups, navs, list group, alert, spinner,
placeholder, theme colors, focus ring and visually-hidden helpers) from Bootstrap's Sass sources,
and Lit adopts the resulting sheet, one `CSSStyleSheet` object, into every shadow root. It is
about 76 kB minified (12 kB gzipped), loaded once per page with the first component.

Light DOM was rejected because the page's CSS would then style the markup. When the components were
written that CSS was Bootstrap 5. The skin is on Bootstrap 6 now, but the rules of the theme and the
portlets would still leak in. Inputs for passwords are the exception (see "Password fields").

Consequences:

* Markup is Bootstrap 6 from the start: `btn-solid theme-primary`, `list-group`,
  `alert theme-danger`, `visually-hidden`, and so on. Fonts and text color are inherited from the
  page.
* Bootstrap 6 puts its design tokens on `:root, :host`. Compiled from source without Bootstrap's
  PostCSS step, they are unprefixed (`--primary-bg`, `--spacer`). Those of the page start
  with `--bs-`, because the skin has Bootstrap's compiled CSS. Because the tokens are set on each component's host, a
  skin themes components by setting tokens on the elements themselves, as in
  `up-favorites { --primary-bg: #8c1d40; }`. Tokens set only on the page's `:root` do not reach
  them.
* Components follow the page's `color-scheme` rather than Bootstrap's `light dark` default, so a
  component does not turn dark inside a light portal page. This needs the browser's own
  `light-dark()`, which came with Chrome and Edge 123, Firefox 120 and Safari 17.5.
* Text sizes and lengths follow the skin's `--up-rem-scale` (see the next section).
* Components draw their own small SVG icons; icon fonts (Font Awesome) do not reach into shadow
  roots.
* Add a partial to `bootstrap.scss` only when a component needs it: the sheet is shared, but
  every byte is parsed.

The browser tests check that the sheet is shared, that tokens and components apply inside the
shadow root, that the page can theme a component, and that the color scheme follows the page.

### Sizes on a skin's root font size

A rem in a shadow root resolves against the page's `html` element. Respondr sets that to 10px, and
Bootstrap 6 gives its sizes in rem. Without a correction a button would have 10px text and be
24.5px tall, where the portlets of 5.17 had 14px and 34px.

`src/lib/styles/rem-scale.ts` corrects this. `scaleRem()` rewrites each rem length of the shared
sheet as a multiple of `--up-rem`, and `remScaleHost` sets `--up-rem` on the host to
`calc(1rem * var(--up-rem-scale, 1))`. Respondr's `common.css` sets `--up-rem-scale: 1.4` on
`:root`, beside its 10px root. A button then has 14px text and is 33.5px tall. The stylesheet of
the [admin pages](../admin-pages/README.md) goes through the same functions in `vite.config.ts`.
[UPGRADING-6.0](../../UPGRADING-6.0.md#web-components-scale-their-sizes-by---up-rem-scale) says how
a skin sets the factor.

For a component's author:

* Write `calc(1.25 * var(--up-rem))` in the component's own styles, and not `1.25rem`. Only the
  shared sheet is rewritten.
* `var()` isn't allowed in the condition of `@media` and `@container`. A rem there is the browser's
  initial font size.
* The browser tests run on a root of 16px and don't show a missing factor.
  `up-reset-my-layout.root-font.browser.test.ts` sets Respondr's root and factor. Copy its set-up
  for a component whose size matters. There is no check that a skin's factor fits its root.
* Respondr's root is in px. The components on it ignore the font size that a user has chosen in
  the browser.

These alternatives were rejected:

* Redefining Bootstrap's tokens on `:host` misses 42 of the sheet's 146 rem lengths (Bootstrap
  6.0.0-alpha.2), because class rules such as `.table` and `.dialog` set them again.
* Removing the 10px root from Respondr would change each rem length in the stylesheets of the
  portlets.
* Sizes in px for each component would ignore a skin's own scale.

### Matching the look of the page

The rules of the skin don't reach into a shadow root. A component that has to look like the page
around it sets tokens on its own host, where a skin can change them. `<up-search-launcher>`, the
search in the page header, is the example. It sets Bootstrap's `--btn-input-*` tokens and its own
`--search-button-bg`, `--search-button-border-color` and `--search-button-color` on `:host`, and
passes the Bootstrap ones to the `<up-search-box>` inside it with `inherit`. The values are in px,
because the header search has a fixed height of 34px. A skin changes them on the element:

```css
up-search-launcher {
    --btn-input-min-height: 40px;
}
```

The box's attribute `icon-button` hides the word "Search" visually and keeps it as the button's
name. The place in the header comes from `header.css`, because the element itself is in the page.
The tests are in `up-search.browser.test.ts`, "up-search-launcher in the page header".

### Password fields

Password managers search the document and don't see into a shadow root. A component with a field for
a user name or a password puts those inputs in its light DOM. `<up-self-edit-account>` is the
example:

* It adds a `<form slot="credentials">` as its own child, and the shadow root has the slot. The form
  is there only while the user edits.
* The user name is a read-only input with `autocomplete="username"`. The others have
  `current-password` and `new-password`.
* The other inputs stay in the shadow root.
* The page's CSS applies to this form, and its ids have to be unique on the page.

The browser test "puts the user name and passwords where password managers look for them" and
uPortal-start's `tests/ux/smoke/self-edit-account-component.spec.ts` look for the inputs from the
document.

### Charts

Components that draw charts use Apache ECharts. Import it from `echarts/core` and register only
the chart types, components and renderer the component needs (`echarts.use([...])`), so a page
loads only the chart code it shows. Do not use Google Charts or Chart.js. No component draws a
chart yet. The first one adds `echarts` to `package.json` at an exact version.

The statistics reports already build their data as a `ReportTable` (uPortal-web,
`org.apereo.portal.web.report`): typed columns and one value per column in each row. Jackson
writes it as the DataTable JSON that today's Google Charts pages read, and `ReportTableRenderer`
writes CSV and HTML. When a report becomes a component, its REST endpoint returns
that table's columns and rows as plain JSON, and the component passes the rows to ECharts as a
`dataset`. Turn on ECharts' `aria` option so screen readers get a description of each chart.

### State machines

**Rule:** a component with more than trivial state models it as an
[XState v5](https://stately.ai/docs/xstate) state machine and runs it through
`ActorController`. Trivial means one or two independent flags, such as a disclosure that is open
or closed; anything with loading, failures, requests in flight or modes is not trivial.

* **The machine** is a pure module next to the component, `<tag>.machine.ts`, built with
  `setup({ types, actors, guards, actions }).createMachine(...)`. It has no DOM access. Side
  effects such as REST calls are `fromPromise` actors declared in `setup` (pass their `signal`
  to `ApiClient`), so tests replace them with `machine.provide({ actors })`. The machine does not
  format what the element shows. Notices, focus targets and live region text are plain data in
  the context, and the element turns them into messages and DOM.
* **The template** renders from the snapshot: `snapshot.matches(...)` for states,
  `snapshot.hasTag(...)` for cross-cutting facts such as `busy` (rendered as `aria-busy`), and
  context data. Boolean properties don't repeat the machine's state. User actions send
  events, and a key handler calls `preventDefault()` only when `snapshot.can(event)`.
* **The adapter**, `src/state/actor-controller.ts`, is a Lit `ReactiveController` used by
  composition, `new ActorController(this, machine, options)`, on any `LitElement`. It depends on
  `lit` and `xstate` only, so it could be published on its own. Snapshot, selected value and
  events are inferred from the machine (sending an event the machine does not define is a type
  error).

```ts
readonly #favorites = new ActorController(this, favoritesMachine, {
    input: () => ({ api: this.api }),                       // properties in, at the first connect
    events: { 'favorite.removed': 'up-favorite-removed' },  // emitted events out, as DOM events
    // selector: (snapshot) => ..., compare: (a, b) => ...  // re-render only when this changes
});

protected override willUpdate(changed: PropertyValues<this>): void {
    super.willUpdate(changed);
    // Later property changes reach the machine as explicit events; no two-way binding
    if (this.hasUpdated && changed.has('csrfToken')) {
        this.#favorites.send({ type: 'api.changed', api: this.api });
    }
}
```

The adapter behaves as follows:

| Concern | Behavior |
| --- | --- |
| First connect | Creates the actor with `input()` and starts it. Its first snapshot joins the element's first update, and the element renders once. |
| Disconnect | Unsubscribes, keeps `getPersistedSnapshot()` and stops the actor. It doesn't update the host afterwards. |
| Reconnect (the element moved) | Restores the actor from that snapshot, with the state it had before the move. |
| A promise in flight across a move | Stopping aborts it (its `signal` fires) and ignores its result. The restored actor starts it again with the same input. Invoked requests must be safe to repeat, as the favorites API's DELETE (404 counts as removed) and move (no-op when in place) are. |
| Events sent while disconnected | Queued and delivered in order once the actor runs. |
| Rendering | `requestUpdate()` only when the selected value changes (`Object.is`, or `compare`). |
| Machine `emit` | Mapped emitted events become bubbling, composed `CustomEvent`s on the host whose `detail` is the emitted event without its `type` (`toCustomEvent`). |

Alternatives considered:

* **Robot3 with lit-robot:** smaller, but a second state vocabulary next to the statecharts that
  the model-based tests and the Stately tooling understand.
* **@xstate/store:** event-driven stores, not statecharts: no hierarchy, parallel regions,
  guards, invoked actors or the graph tooling.
* **Plain reactive properties:** flags such as `busy` and `editing` hold the states, and a test has
  no list of them to walk through.
* **`xstate-lit` 2.0.5:** rejected. It was last published in January 2024 and lists no
  repository or license.
* There is no official `@xstate/lit`. Lit's template compiler (`@lit-labs/compiler` 1.1.2) also
  stays out, because it is still a Lit Labs package.

Development-time inspection (`@statelyai/inspect`) is not wired in. Adding it would need a
dev-only import that production bundles leave out.

### Testing

`vp test` runs two Vitest projects:

* `unit` (`*.unit.test.ts`), in Node, for logic without a DOM;
* `browser` (`*.browser.test.ts`), in headless Chromium through Playwright, for everything that
  touches custom elements, shadow DOM, styles, focus and the keyboard.

The nightly set of CI, which is started by hand, also runs the tests of the HTML editor in Firefox
and WebKit. Once Playwright has installed that browser,
`TEST_BROWSER=webkit npx vp test run src/components/up-html-editor` does the same.

Every component's browser tests cover each rendering state (loading, empty, error, populated);
interactions and the events they emit; attribute and property reflection; the messages it uses;
keyboard navigation and focus; an axe-core accessibility check in each state
(`src/test-support/axe.ts`, WCAG 2.2 A and AA); and its REST calls against stubbed responses,
including 401, 403, 500, network failures and malformed bodies. REST calls are stubbed by
replacing `fetch` with a small router of real `Response` objects (`src/test-support/fetch-stub.ts`)
rather than with MSW: there is no service worker to install in the browser runner, and the stub
records each request for assertions. Snapshots are only for small, stable markup.

A component that waits or counts down takes its timers from a `clock` property (`now`, `after`,
`every`), and its tests pass a `ManualClock` (`src/test-support/manual-clock.ts`), which runs
timers only when the test moves it. Vitest's fake timers are not used in the browser project,
because they also stop the timers of the test runner itself.

A component with a machine adds two kinds of tests:

* **Machine tests** (`<tag>.machine.unit.test.ts`, Node): every transition, guard, action and
  error path, with the REST actors replaced through `machine.provide({ actors })` by promises
  the test settles.
* **Model-based tests** (`<tag>.model.browser.test.ts`, Chromium): `@xstate/graph`'s
  `getShortestPaths` (and `getSimplePaths` where the graph is small) generate paths through the
  machine. The test mounts the real element for each path, plays each step as a user action or
  as the REST response the step stands for (`xstate.done.actor.*`, `xstate.error.actor.*`), and
  checks that the rendered output and its accessibility attributes match the state after every
  step, with axe in the last state of the path. The state key passed as `serializeState` must
  include all the context the element renders, not only the state value.

Coverage (V8) must stay at 90% or more of lines, branches, functions and statements in every
source file, not only in total. `vp test` fails below that. The report is in `build/coverage`.

## Adding a language

The release has English, Spanish and French text for every component message. The
other bundles in uPortal (de, ja, lv, mk, sv) show English for component keys until someone
translates them. A site adds a language without changing code:

1. **Add the bundle.** Put `Messages_<language>.properties` (`Messages_pl.properties`,
   `Messages_ar.properties`) in `properties/i18n`, in a site overlay of the uPortal webapp.
   Write it in UTF-8. The portal formats each message with `MessageFormat`, so write
   each apostrophe twice and keep the placeholders. A bundle for a language alone serves all its
   forms: `Messages_zh.properties` answers `zh-TW`, `zh-Hant-TW` and `zh_TW`. Keys it lacks
   come from `Messages.properties`.
2. **List the locale.** Add it to `org.apereo.portal.i18n.LocaleManager.portal_locales`, so
   users can choose it in the User Locales Selector.
3. **Write the plural forms the language uses.** A message with a count is a family of keys, one
   per CLDR plural category. English, Spanish and French use `.one` and `.other`, Polish
   `.one`, `.few`, `.many` and `.other`, Arabic all six (`.zero`, `.one`, `.two`, `.few`,
   `.many`, `.other`). Components ask for every category, and fall back to `.other`, then to the
   bare key (`pluralKey` in `i18n.ts`). Numbers and dates need nothing in the bundle.

**Right to left.** Components set `dir="rtl"` for Arabic, Hebrew, Persian and Urdu (and any
language the browser's `Intl.Locale` says is written right to left), and their styles use
logical properties only: the `uportal/logical-css` lint rule (`src/lint/logical-css.ts`) refuses
`margin-left`, `text-align: right` and the like in `css` templates and SCSS. An icon that points
left or right takes the `mirror-rtl` class. The page around the components mirrors as well. Respondr
sets `<html dir>` from the same locale and links a mirrored stylesheet (see
[Right-to-left pages](../internals/theme-and-skins.md#right-to-left-pages)).

**Pseudo-locales.** uPortal-start's `tests/i18n/pseudo-locales.ts` turns English text into two
test-only locales, built at test time and never released:

* `en-XA`: accented, about 40% longer and in [brackets], for English written into the code
  (text without brackets) and for text cut off by its box;
* `ar-XB`: the same, written right to left between RIGHT-TO-LEFT OVERRIDE and POP DIRECTIONAL
  FORMATTING, with Arabic as its language, so the layout must mirror.

`tests/ux/i18n/pseudo-locales.spec.ts` renders each component in both, at the width of a narrow
column, by answering `/api/v6-0/messages` with the portal's English messages transformed. It
fails on text outside brackets that is not data, on clipped text, on a select arrow over its
value, and on a layout that does not mirror in `ar-XB` (or mirrors in `en-XA`). A theme test can
use the same functions; to render the whole portal in a pseudo-locale, the test portal also
needs the bundle on its classpath and the locale in `portal_locales`.

## REST APIs for web components

Components get their data from Spring MVC `@RestController`s in `uPortal-api-rest`, with
Jackson for JSON. Conventions:

* Paths start with `/api/v6-0/`, as in `/api/v6-0/favorites`.
* The user is the one of the portal session, established by Spring Security's
  pre-authentication filter (or an OIDC bearer token, see above). Controllers use the portal's
  services (`IPersonManager`, the user's layout manager, `IAuthorizationService`) and answer 401
  to guests when the resource is personal.
* Unsafe requests to `/api` need Spring Security's CSRF token, except requests with a bearer
  token. `PortalCsrfSecurityRequestMatcher` decides this, and lists the few addresses with other rules.
* Refusals answer a JSON body with a `message`, and a status the component can map to text: 400,
  401, 403, 404 or 409.
* Use `@GetMapping` and its siblings, `ResponseEntity` and constructor injection, and test the
  controllers with MockMvc.

### Favorites

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/favorites` | `{"collections": [...], "portlets": [...], "marketplaceUrl": ...}` in layout order; one entry per portlet, only portlets the user may render. A guest gets the guest layout's favorites, all locked. The other requests answer a guest 401. |
| `POST /api/v6-0/favorites` with `{"fname": "calendar"}` | 201 and the new favorite (or 200 and the existing one). It answers 403 without the `FAVORITE` permission, 404 for an unknown portlet, and 409 when the layout has no favorites folder. |
| `DELETE /api/v6-0/favorites/{nodeId}` | 204, after removing every copy of the portlet. 403 for a locked favorite. |
| `POST /api/v6-0/favorites/{nodeId}/move` with `{"before": "<nodeId>"}` or `{"after": "<nodeId>"}` | 200 and the favorites. It moves a favorite among those of the same kind, and answers 403 for a locked one. |

A favorite collection or portlet carries its layout `nodeId`, `name`, `url`, `moveAllowed` and
`deleteAllowed`; a portlet also its `fname`, `description`, `target` and `iconUrl`. The service
reuses `FavoritesUtils` and the user's layout manager, so the distributed layout manager's rules
for locked fragments apply.

### Search

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/search?q=cartoon` | `{"query": "cartoon", "groups": [{"type": "people", "results": [...]}, {"type": "portlets", "results": [...]}]}`. The answer has one group for each search strategy, in the order of their types, including a group without results. |
| `GET /api/v6-0/search?q=...&type=people` | Only the strategies whose types the request lists, where `type` is repeated or holds types separated by commas, and an unknown type doesn't add a group. |
| A blank `q`, or one over 200 characters | 400 with a `message`. |

A group has its `type`, a `label` (the tab name of a remote provider, else null), its
`results` and `failed`, which is true when that strategy threw: the other groups still answer. A
result carries a `title` (its `displayName`, `title` or `name` attribute), a `url` (null for
people) and its other `attributes`, each a list of strings in the order the strategy returned
them. `SearchService` runs the `ISearchStrategy` beans that `/api/v5-0/portal/search` runs (the
Lucene portlet index and the directory lookup), plus the remote JSON search providers, and turns
maps and beans alike into that form. Guests may search; each strategy finds what the user may
see.

Remote JSON search providers (`RemoteJsonSearchStrategy`) are configured in portal properties
under `org.apereo.portal.search.remote.` (see `portal.properties` and UPGRADING-6.0). Each one
GETs a URL with the query encoded into it and sends only its configured headers, never the user's
cookies. It doesn't follow redirects or wait longer than its timeout. JSON Pointers map the
answer to results. Their tests run against a loopback HTTP server.

### Popular Portlets

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/popular-portlets?days=30&locale=en-US` | `{"days": 30, "portlets": [...]}`, with the portlets that users added to their layouts in the last `days` days (1 to 365, default 30). The most added comes first, and ties are sorted by fname. Other values of `days` get 400. Guests may ask. |

A portlet has its `fname`, `title` and `description` in the `locale` (default the request's),
its `url` (`<context path>/p/<fname>`) and its `count`. `PopularPortletsService` sums the daily
portlet-layout aggregations of the group of all users, as the portlet did. It leaves out deleted
portlets and those that the user may not subscribe to.

### Self edit account

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/account` | `{"username": ..., "details": [...], "canEdit": ..., "editable": [...]}`; each attribute has its `name`, its `label` in the user's language and its first `value` (or `null`). `editable` is empty unless `canEdit`. |
| `PUT /api/v6-0/account` with `{"attributes": {"department": "..."}, "password": "...", "confirmPassword": "...", "currentPassword": "..."}` | 204. An attribute left out keeps its value, an empty one is removed. 403 when the user may not edit their account or one of the attributes. 400 with a `code` (`passwords.must.match`, `please.enter.current.password`, `current.password.doesnt.match`) for a refused password. |

`SelfEditAccountService` works on the user of the portal session and never takes a user name from
the request; the permission rules stay in `UserAccountHelper` (a local account, `UP_USERS`
`EDIT_USER` on `SELF`, `EDIT_USER_ATTRIBUTE` per attribute). The API never logs, returns or
reports a password, and answers an unreadable body without the parser's message, which can quote
the body.

`<up-self-edit-account>` replaces the Password Management portlet: the machine's states are
`loading`, `failed`, `viewing`, `editing` (`idle` or `saving`) and `saved`, and the passwords stay
in its context only while the form is open.

### Reset My Layout

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/layout/reset` | `{"userName": "student"}`, the signed-in user whose layout a reset acts on. |
| `POST /api/v6-0/layout/reset` | 200 and the same body, after the reset. The user comes from the session. |

Guests get 401, and answers are not cached. `ResetMyLayoutRESTController` calls
`IUserLayoutHelper.resetUserLayoutAllProfiles`: the layout goes back to the default one, and the
structure and theme preferences of each of the user's profiles are deleted. All profiles share one
layout. The helper also purges the user's cached layout after the commit, so every session of the
user shows the default layout at its next page load.

### Background Preference

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/background-preference/{fname}` | `{"containerSelector": ..., "images": [{"url", "thumbnailUrl", "caption"}, ...], "selected": url or null}` |
| `PUT /api/v6-0/background-preference/{fname}` with `{"selected": url or null}` | 200 and the same body, with the choice saved. 400 for a URL that is not one of the offered images. |

`fname` must be a Background Preference channel that the user may use, else 404 (401 for a guest).
`selected` can be an image that isn't offered, such as the definition's own default. The choice is the `*SelectedBackgroundImage` preference of the user's own
portlet entity for the channel, the one the portlet used.

### User locale

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/locale` | `{"selected": "fr_FR", "current": "fr_FR", "locales": [{"code": "en_US", "tag": "en-US", "name": "anglais", "nativeName": "English"}, ...]}`: the portal's locales in `portal_locales` order. `name` is the locale's name in the user's current language, and `nativeName` the one in its own language, with a capital first letter. The component shows the name from `Intl.DisplayNames`, and `nativeName` when the browser doesn't have one. `selected` is null when the user has not chosen one, or chose one the portal no longer offers. `current` is the locale the page is rendered in, which the component checks when `selected` is null. |
| `PUT /api/v6-0/locale` with `{"code": "fr_FR"}` | 200 and the same body, now in the new language. 400 for a code that is not one of the portal's locales. |

Guests may call it: their choice goes into the session. A signed-in user's choice also goes into
their stored locales. The service reuses `UserLocaleHelper`, which the portlet's flow called.

### Session

| Request | Answer |
| --- | --- |
| `GET /api/v6-0/session` | `{"maxInactiveIntervalSeconds": 1800}`, the session's timeout. Zero or less means it never expires. |
| `POST /api/v6-0/session/keep-alive` | 200 and the same body. The request itself extends the session, as any request does. |

Guests and requests without a session get 401. Answers have `Cache-Control: no-store`.
`SessionTimeoutRESTController` reads the session with `getSession(false)`.

## Reference conversion: Favorites

The Favorites portlet (Spring Portlet MVC, four JSPs, an EDIT mode) is the first portlet
converted to a web component, and the pattern for the next ones.

| Portlet | Web component |
| --- | --- |
| `FavoritesController` (VIEW) and `FavoritesEditController` (EDIT), `jsp/Favorites/*.jsp` | `<up-favorites>` (`uPortal-webcomponents/src/components/up-favorites`) |
| Model built from the layout in the controllers | `GET /api/v6-0/favorites` |
| Unfavorite: a portlet action in EDIT mode, `/api/layout?action=removeFavorite` in VIEW | `DELETE /api/v6-0/favorites/{nodeId}` |
| Drag-and-drop reordering in EDIT mode (`/api/layout?action=movePortletAjax` / `moveTab`) | "Reorder favorites": move-up and move-down buttons, and Alt+Up / Alt+Down, through `POST /api/v6-0/favorites/{nodeId}/move` |
| EDIT mode, with lock icons and their legend | The same view, with reordering switched on in place; Escape switches it off |
| `FavoritesController.maxHeightPixels` preference | `max-height-pixels` attribute, through `webComponent.preferenceAttributes` |
| `org.apereo.portal.portlets.favorites.MarketplaceFunctionalName` | The same property, returned by the API as `marketplaceUrl` |
| Messages in `Messages.properties` | The same keys, plus new ones for the new controls |

Adding a favorite stays where it was: the theme's portlet options menu ("Add to my Favorites"),
which still calls `/api/layout?action=addFavorite`. The API also accepts
`POST /api/v6-0/favorites` for clients that add favorites themselves.

The component follows the testing bar above. Its browser tests cover the loading, empty, error
(500, 403, 401, malformed and non-JSON bodies, network failure) and populated states, each
checked with axe; removing, with focus moving to the next favorite and the outcome announced in
a live region; reordering with the buttons and the keyboard, focus kept on the moved favorite;
`max-height-pixels`, the maximized window state and the messages loaded from the portal.

Its states are the machine in `up-favorites.machine.ts`: `loading`, `failed.retryable`,
`failed.sessionExpired`, `empty`, and `list`, which runs two regions in parallel, `mode`
(`viewing` or `editing`) and `request` (`idle`, `removing` or `moving`, one change at a time).
Changes are pessimistic: the list changes when the portal confirms. After a failure it is as it
was, with a notice. The model-based tests walk the ten state values on the shortest paths, with
each combination of state, notice and order that the test events can produce. axe checks each.

### Converting existing channels

A portal upgraded from 5.x has definitions whose descriptor is the framework portlet `Favorites`, or
another portlet that a web component replaced. A channel is a Favorites channel by that descriptor,
whatever its fname. Such definitions are converted in these places, which all take the
rules from one class, `WebComponentConversion` (uPortal-io-types):

* **The import.** `ExternalPortletDefinitionUnmarshaller` converts each definition before it stores
  it. An import upgrader (`XsltDataUpgrader`) can't do this, because it runs only for a data version
  without an importer, and 5.17 already exports version 5.0. So the format has no new version, and
  a file from any version is converted.
* **The copy tool.** The rule `convert-portlets` in `from-5.17.rules` works out the changed rows
  before the copy (`WebComponentConverter`, uPortal-db-migrate). It sets the type and the portlet name
  in `UP_PORTLET_DEF` and replace the rows in `UP_PORTLET_DEF_PARAM`. A source without the type
  also gets a row in `UP_PORTLET_TYPE`. The verification expects the converted rows.
* **In place.** `StoredPortletDefinitionConverter` converts the definitions in the portal's own
  database, for a site that doesn't copy it. uPortal-start's `dataConvertPortlets` task runs it.

The class says for each portlet which component replaced it, which preferences become attributes,
and which preferences and values the component can't honor. Those are reported in the import's log
and as warnings of the copy tool. Everything else in the definition stays. UPGRADING-6.0 describes
what a site sees.

A portlet that is converted later needs a rule in that class, with a 5.17 definition in
`WebComponentConversionTest`.

### The removed portlets

The Favorites, Popular Portlets, Self-Edit Account, Reset My Layout, Background Preference, User
Locale, Session Timeout and Search portlets are gone. These parts of them stay:

* `FavoritesUtils` and the options menu's script, for the APIs and the theme;
* the `reset-user-layout` flow, which no portlet or page of uPortal uses any more;
* `UserAccountHelper` and `UserLocaleHelper`, for the APIs and other portlets.

### Reset My Layout

The Reset My Layout portlet (Spring Web Flow `reset-my-layout`, one JSP of its own and two of the
shared `reset-user-layout` subflow) is `<up-reset-my-layout>`
(`uPortal-webcomponents/src/components/up-reset-my-layout`). The flow's views are the machine's
`ready` states: `start` (Reset Now), `confirming` (Reset Layout and Cancel), `resetting` and `done`
(Continue). Its actions are the two requests above. The component keeps the portlet's message keys.
Spring Security answers 403 to the CSRF token of a session that ended. The component treats that
like a 401 and asks the user to sign in again.

### Background Preference

The Background Preference portlet (Spring Portlet MVC, one JSP) is
`<up-background-preference>` (`uPortal-webcomponents/src/components/up-background-preference`).
Its machine has `loading`, `failed`, `signedOut` and `ready` (`closed`, `open`, `saving`). The
background belongs to the page, outside the shadow root, so `page-background.ts` keeps one
constructable stylesheet per document in `document.adoptedStyleSheets` and replaces its single
rule on every change. The rule is built with `insertRule` and the CSSOM, so a selector or URL
cannot add rules.

## Conversion: Session Timeout

| Portlet | Web component |
| --- | --- |
| `SessionTimeoutViewController`, `jsp/SessionTimeout/*.jsp`, `scripts/session-timeout.js` | `<up-session-timeout>` (`uPortal-webcomponents/src/components/up-session-timeout`) |
| Session timeout read in the controller (`getMaxInactiveInterval`) | `GET /api/v6-0/session` |
| Keep-alive: `GET` of `resetSessionURLFragment` (`/api/ajax-success`) | `POST /api/v6-0/session/keep-alive` with the CSRF token |
| jQuery UI modal dialog | Native `<dialog>` shown with `showModal()`, Bootstrap 6 Dialog styles |
| `alert('Error resetting your session!')` | The same text in an alert inside the dialog (`session-timeout.keep-alive.failed`) |
| Preferences `enabled`, `dialogDisplaySeconds`, `logoutURLFragment` | Attributes `enabled`, `dialog-display-seconds`, `logout-url`, through `webComponent.preferenceAttributes` |
| Preference `resetSessionURLFragment` | Dropped: the keep-alive is the API |

As in the portlet, the warning opens 30 seconds plus `dialog-display-seconds` before
the session expires, and the user is logged out when the countdown reaches zero. Tabs share the
logout time under the portlet's `localStorage` key, `UportalSessionTimeoutLogoutTime`, so a tab
that still runs the portlet and one that runs the component postpone each other's warning.
`logout-url` must be a path in the portal, or the component uses `/Logout`. When
`GET /api/v6-0/session` fails with a 5xx, a network error or a malformed body, the element
assumes the portlet script's default of 30 minutes and still warns. Only a 401 turns the warning
off.

Its machine, `up-session-timeout.machine.ts`, has the states `disabled`, `loading`, `inactive`
(a guest, or a session that never expires), `waiting`, `warning` (`idle`,
`extending` or `failed`) and `ended`. The timers are invoked callback actors that send
`warning.due`, `tick`, `postponed` and `expired` with the times in the event, so the machine
never reads the clock. The model-based tests walk every state but `disabled` through 38
shortest paths and 23 simple paths, moving the element's clock to the time each timer event
stands for.

### Converting the next portlet

1. Write the REST API first (`@RestController` under `/api/v6-0/`, a service on the portal's
   existing services, MockMvc and unit tests).
2. Add `src/components/<tag>/<tag>.ts` (a subclass of `UpElement`), its machine
   (`<tag>.machine.ts`, see "State machines"), its API client and validators, its messages, and
   its tests (machine, model-based and browser); add the tag to `components` in
   `vite.config.ts`. Each new message key gets its Spanish and French text in the same commit,
   with each apostrophe written twice (see "Translations").
3. Turn portlet modes into in-place states, preferences into `webComponent.preferenceAttributes`,
   and portlet actions into REST calls.
4. Publish the channel as a Web Component in uPortal-start's data, retarget its Playwright specs,
   add one that renders the component for a user whose locale is Spanish and one whose locale is
   French (see `tests/ux/i18n/web-components-locale.spec.ts`), and add the portlet to
   `WebComponentConversion` so that existing definitions are converted.

## The Search conversion

The Search portlet had two modes, chosen by its `RESTSearch` preference. uPortal-start used the
REST mode, which the components replace. The event mode, where portlets answered `SearchRequest`
portlet events, is removed with the portlet; remote JSON search providers take its place (see
UPGRADING-6.0).

| Portlet | Web component |
| --- | --- |
| `SearchPortletController` in REST mode, `jsp/Search/searchRest.jsp` | `<up-search>` (`src/components/up-search/up-search.ts`) |
| The launcher view, `jsp/Search/searchLauncher.jsp` (`searchLaunchFname` preference) | `<up-search-launcher>`, `search-fname` attribute |
| `/api/v5-0/portal/search` | `GET /api/v6-0/search` |
| Portlet action, then a render with the `query` parameter | A link to `/p/search/max?query=...`, which the portal redirects to the render URL with `pP_query`; `<up-search>` reads `pP_query`, else `query` |
| jQuery UI autocomplete over `/api/portletList` (`autosuggestHandler.js`) | `<up-search-box>`, shared by both elements: a search field with a listbox of suggestions |
| Bootstrap 5 pills from `<template>`s | ARIA tabs (`tablist`, `tab`, `tabpanel`) with the arrow, Home and End keys |
| Hardcoded "No Results Found" and tab names from the JSON keys | `search.no.results.found`, `search.results.people`, `search.results.portlets`; a provider's `label`; other types are named after the type |
| Event mode: `searchServices` beans (GSA, Google Custom Search) and portlets answering `SearchRequest` | Remote JSON search providers in portal properties, one tab each; a failed provider shows `search.group.fail` in its tab |

One module, `up-search`, defines all three elements, so both channels name it in
`webComponent.moduleUrl` and the page loads it once.

The states are in `up-search.machine.ts` and `up-search-box.machine.ts`:

* `up-search.machine.ts`: `start` (to `searching` with a query, else `idle`), `searching`,
  `results` (with the selected tab in the context), `failed.retryable` and
  `failed.sessionExpired`. A new search starts from any state and aborts the one in flight.
* `up-search-box.machine.ts`, the type-ahead, two parallel regions: `source` (`loading`, `ready`,
  or `unavailable` when the portlet list fails, which leaves a plain search box) and `popup`
  (`closed`, `waiting` for the 200 ms pause, `open`). The pause is the delay `typeAhead`,
  which the model-based test replays with fake timers.

The field stays a search box for assistive technology, as the portlet's did, with
`aria-autocomplete`, `aria-controls` and `aria-activedescendant` pointing at the suggestions,
and a live region that says how many there are. Escape closes the suggestions or cancels the
pause before the browser clears the field.

Page navigation (opening a URL, reading and updating the query in the URL) goes through
`navigation.ts`. The browser tests replace it and stay on the test page. Only a test
against a started portal sees the redirect that turns `query` into `pP_query`.

## Conversion: Popular Portlets

| Portlet | Web component |
| --- | --- |
| `PopularPortletsController` (VIEW) and `jsp/PopularPortlets/listPortlets.jsp`, a DataTables table | `<up-popular-portlets>` (`uPortal-webcomponents/src/components/up-popular-portlets`) |
| The `popularPortletCounts` resource URL | `GET /api/v6-0/popular-portlets` |
| The days `<select>` (1, 7, 30, 90, 365) | The same choice; a `days` attribute sets the first one |
| DataTables sorting, column filters and paging | `table.ts`: the same order (the Title column sorts by fname), filters, page sizes and texts |
| Texts in the JSP's script | New `popular.portlets.*` keys in `Messages.properties` |

The component shows a table and doesn't use ECharts. The machine,
`up-popular-portlets.machine.ts`, has the states `loading`, `failed.retryable`,
`failed.sessionExpired`, `empty` and `list`. Sorting, filters and paging are context, and
`table.ts` derives the rows shown from it. Choosing other days loads again from any state; the
earlier request is abandoned.

uPortal-start's `tests/ux/portlets/popular-portlets.spec.ts` tests it in a portal. It finds the
controls by role, label and text.

## Conversion: User Locale

The User Locales Selector (`UserLocale`, a Web Flow with one JSP) became `<up-user-locale>`
(`uPortal-webcomponents/src/components/up-user-locale`).

| Portlet | Web component |
| --- | --- |
| `locale-selector` flow, `selectLocale.jsp` | `<up-user-locale>` |
| `UserLocaleHelper.getLocales` and `getCurrentUserLocale` in the flow | `GET /api/v6-0/locale` |
| The form's POST to `UserLocaleHelper.updateUserLocale`, then the portal page re-rendered | `PUT /api/v6-0/locale`, then the component reloads the page |
| Flag images from the resource server | Dropped, because several countries share a language |

The component's states are the machine in `up-user-locale.machine.ts`: `loading`, `failed`, and
`ready` with `idle`, `saving` and `saved`. The change is pessimistic: the page reloads only once
the portal confirms, and a failure keeps the page and shows an alert. In `saved` the form stays
disabled until the new page arrives. The model-based tests play 23 shortest paths, which cover
all five states, and 27 simple paths.

uPortal-start publishes `user-locales-selector` as a Web Component channel. `UserLocaleHelper` stays
for the API, the Translator page and the snooper flow.

## The HTML editor

`<up-html-editor>` (`uPortal-webcomponents/src/components/up-html-editor`) edits the HTML of a
form's text box. It is not a channel of its own. A portlet's page puts it around the text box that
the form sends:

```html
<up-html-editor context-path="/uPortal" label="Content">
    <textarea name="content">&lt;p&gt;Hello&lt;/p&gt;</textarea>
</up-html-editor>
```

The text box stays in the form, and the form sends what is in it. When the component can't
load, the page still has a text box for the HTML. When it loads, it hides the text box and writes
to it only after someone changes the content. Content that nobody changes stays as it was stored.
After each change the component sends `up-content-changed`, with the new HTML in `detail.html`.
The editor follows a reset of the form. When the form is sent while a dialog of the editor is open,
the editor applies what was typed there, or keeps the form when it refuses that. Don't make the
text box `required`, because the browser can't show its message at a hidden field.

It is built on [Tiptap](https://tiptap.dev/). The HTML view is [CodeMirror](https://codemirror.net/),
in a module that loads when someone opens the view.

| Kept | How it is written |
| --- | --- |
| Paragraphs, line breaks, headings, quotes, code blocks, lines | `p`, `br`, `h1` to `h6`, `blockquote`, `pre` with `code`, `hr` |
| Lists | `ul`, `ol`, `li` |
| Text formatting | `strong`, `em`, `s`, `code`, `sub`, `sup` |
| Links | `a` with `href`: `http`, `https`, `mailto`, a path on this site or an anchor on the page. Unusual characters are percent-encoded. |
| Images | `img` with `src`, `alt`, `width` and `height`. The dialog takes `https` addresses and paths on this site. |
| Tables | `table`, `caption`, `tbody`, `tr`, `td`, and `th` with `scope`; `colspan` and `rowspan` |

Everything else is left out, such as `class` and `style` attributes, `div` and `iframe`. When
stored content has such parts, a notice says so before anything is changed, and lists them. It
also says when lists, tables or other blocks can't keep their nesting.
`checkContent` in `content-check.ts` makes that list. `content-schema.ts` defines what is kept, and
`content.browser.test.ts` tests it.

The editor has no upload and no file browser. An image is added by its address.

The machine, `up-html-editor.machine.ts`, has two parallel regions: what is being done (`writing`,
a `dialog` for a link, an image or a caption, or the HTML `source`, which is `loading` or `shown`),
and whether the notice is shown. The text itself is Tiptap's state and not in the machine.

The toolbar is one stop for Tab. The arrow keys, Home and End move in it. Alt+F10 goes from the
text to the toolbar, and Escape goes back. The editor keeps Escape to itself. To close a window
around it, leave the editor with Tab and press Escape then. In a table, Tab goes from cell to cell
and leaves the text after the last one. In a list, Tab indents an item where that is possible. A
page can style the parts `toolbar`, `text`, `source`, `dialog` and `notice`, and set
`--up-html-editor-border`, `--up-html-editor-toolbar-bg`, `--up-html-editor-pressed-bg`,
`--up-html-editor-min-size` and `--up-html-editor-max-size`.
