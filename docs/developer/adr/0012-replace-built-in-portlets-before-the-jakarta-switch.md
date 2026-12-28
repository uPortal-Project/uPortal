---
status: proposed
date: 2026-10-10
decision-makers: Christian Murphy
consulted: none yet
informed: none yet

---

# Replace uPortal's built-in portlets with web components or Thymeleaf pages before the Jakarta switch

## Context and Problem Statement

The `portlet.xml` of uPortal 5.17 declares 37 portlets, and 26 admin flows run in Spring Web Flow's
portlet integration. They run on Spring Portlet MVC, which uPortal now keeps in its own source
(ADR 0011). Keeping that copy working through Spring 6, Spring 7 and the `jakarta` namespace would
mean porting code that Spring removed years ago. The views are 111 JSPs.

Should uPortal port its own portlets through the platform upgrade, or replace them, and with what?

## Decision Drivers

* No Spring Portlet MVC or Web Flow portlet code to port to Spring 6, Spring 7 or `jakarta`.
* Framework upgrades shouldn't wait for a full rewrite.
* Widgets inside portal pages need client-side interaction and reuse by other clients, such as
  mobile apps or uPortal-home.
* Admin tools and security-sensitive forms need CSRF protection and authentication from Spring
  Security, and work without JavaScript.
* The existing Playwright specs should keep testing the same behaviour.

## Considered Options

* Keep the copied Portlet MVC through Spring 5.3 only, and replace each portlet before the `jakarta`
  switch with REST and web components or with Spring MVC and Thymeleaf, chosen per portlet
* Replace everything first, with no copied Portlet MVC
* Keep the copied Portlet MVC through 6.0 and replace the portlets in 6.x
* Web components for everything
* Thymeleaf pages for everything
* Servlet-mode Spring Web Flow 4 with server-side views
* Keep the JSPs

## Decision Outcome

Chosen option: "Keep the copied Portlet MVC through Spring 5.3 only, and replace each portlet before
the `jakarta` switch with REST and web components or with Spring MVC and Thymeleaf, chosen per
portlet", because framework upgrades can continue while the portlets are replaced, and the copied
code never has to move to Spring 6, Spring 7 or `jakarta`.

The choice per portlet stands, but the order changed. Some portlets weren't replaced yet when uPortal
moved to `jakarta`, so the copied Portlet MVC moved to `jakarta` and Spring 7 too. It can go when the
last of these portlets is replaced.

| State in 6.0 | Portlets |
| --- | --- |
| Admin pages with Thymeleaf | Portlet, Groups, Permissions, User, Portal and Fragment Administration, Exit Fragment Administration, Cache Manager, Attribute Swapper, Fragment Audit, Tenant Manager, Toggle Resources Aggregation, Translator |
| Web components | Favorites, Popular Portlets, Search, User Locale, background preference, Session Timeout, Self-Edit Account, Reset My Layout |
| Still on Portlet MVC | Import/Export, Statistics, Portal Activity, SQL Query, Dynamic Respondr Skin, Login, Forgot Password, Portlet Marketplace, Directory, IFrame, Image, Error, Snooper, JspInvoker, Google Analytics, Soffit Connector |

The rule for each portlet:

* **A web component with a REST API** when it is a widget inside portal pages next to other
  content, used by end users, needing client-side interaction, or reused by other clients. The
  component is a Lit custom element (ADR 0013), placed through a new web-component channel type.
* **A Spring MVC page with Thymeleaf** when it is a full-page tool or form flow: an admin console,
  a multi-step wizard, or a security-sensitive form such as login, password or account. Spring
  Security's CSRF protection and authentication apply directly, no JavaScript build is needed, and
  pages work without JavaScript. Wizards use plain controllers with session-scoped state.
  Servlet-mode Spring Web Flow 4 is allowed where a flow is complex enough to need it.

The default mapping, which each conversion could change. Self-Edit Account and Reset My Layout became
web components, because users place them in their layouts:

| Kind | Portlets |
| --- | --- |
| Thymeleaf admin console under `/uPortal/admin/` | Portlet, Groups, Permissions, User, Portal and Fragment Administration, Exit Fragment Administration, Import/Export, Cache Manager, Attribute Swapper, Fragment Audit, Statistics and Portal Activity, SQL Query, Tenant Manager, Toggle Resources Aggregation, Translator, Dynamic Respondr Skin |
| Thymeleaf full-page user flows | Login, Forgot Password, Self-Edit Account (with update and reset password), Reset My Layout |
| Web components with REST, placeable in layouts | Favorites, Portlet Marketplace, Search, Directory, Popular Portlets, User Locale, background preference, Session Timeout |
| Built-in channel types, or dropped | IFrame, Image, Error, Snooper, JspInvoker, Google Analytics (becomes skin configuration) |

The Soffit connector, itself a Spring Portlet MVC portlet today, is proposed to become a
rendering pipeline component.

The web-component channel type renders the custom element and its module script, and passes it the
locale, window state and preferences. REST calls from a portal page use the user's session, and other
clients can send the portal's JWT. The XML import and the copy tool turn portlet definitions that
reference the replaced portlets into web-component channel definitions.
[Web components](../web-components/README.md) describes both.

The admin pages use Thymeleaf 3.1 with `thymeleaf-spring6`. The rendering pipeline puts the page into
the maximized channel, so admin pages keep the portal's header, navigation and footer around them. The
portlet's entry in `portlet.xml` stays, so the definitions of a site work without a change.
[Admin pages](../admin-pages/README.md) describes this.

### Consequences

* Good, because a replaced portlet doesn't use Portlet MVC or Web Flow portlet code any more.
* Good, because admin and account pages get Spring Security's CSRF and authentication without
  portlet-specific code.
* Good, because widgets can be reused outside the portal through their REST APIs.
* Bad, because uPortal has two UI stacks, Thymeleaf and web components.
* Bad, because 37 portlets and 26 flows have to be rewritten.
* Bad, because the copied code stays, and was ported to Spring 7 and `jakarta`, until the last portlet
  is replaced.
* Bad, because adopters who customized the JSPs of these portlets have to move their changes.

### Confirmation

The specs under `tests/ux/admin` in uPortal-start and the related portlet specs have to keep
passing against the new pages, asserting the same behaviour. Each converted portlet removes its
dependency on Spring Portlet MVC and Web Flow. `WEB-INF/portlet.xml` shows what is left: the entries
whose class is `DispatcherPortlet` or extends it.

## Pros and Cons of the Options

### Keep the copied Portlet MVC through Spring 5.3 only, and replace each portlet before the `jakarta` switch with REST and web components or with Spring MVC and Thymeleaf, chosen per portlet

* Good, because each portlet gets the kind of UI that fits its use.
* Good, because the Spring 5.3 step needs only small, known changes to the copied code (37 compile
  errors in 6 files against Spring 5.3.34 and Web Flow 2.5.1).
* Bad, because the copied code still needs those Spring 5.3 changes.

### Replace everything first, with no copied Portlet MVC

* Good, because no Portlet MVC code is copied at all.
* Bad, because every framework upgrade stalls until the rewrite is done.

### Keep the copied Portlet MVC through 6.0 and replace the portlets in 6.x

* Good, because the rewrite isn't on the path to 6.0.
* Bad, because code that is about to be deleted would be ported through Spring 6, Spring 7 and
  `jakarta` first.

### Web components for everything

* Good, because uPortal would have one UI stack.
* Bad, because form-heavy admin wizards become a heavier rewrite, with more client-side security
  code and a JavaScript build for every tool.

### Thymeleaf pages for everything

* Good, because uPortal would have one server-side UI stack.
* Bad, because widgets couldn't be placed inside portal page regions without a server-fragment
  channel type.

### Servlet-mode Spring Web Flow 4 with server-side views

* Good, because the flow XML could be reused.
* Bad, because it keeps a second UI stack next to Spring MVC. It stays allowed for flows complex
  enough to need it.

### Keep the JSPs

* Good, because JSPs work on Tomcat 11.
* Bad, because they are the legacy stack this work retires, and the portlet framework behind them
  would still need porting.

## More Information

* The bundled portlet WARs from other repositories aren't affected. They keep running in Pluto
  (ADR 0011).
* [Thymeleaf with Spring](https://www.thymeleaf.org/doc/tutorials/3.1/thymeleafspring.html)
