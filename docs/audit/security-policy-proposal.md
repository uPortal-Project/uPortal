# Proposal: a security policy

uPortal has no security policy yet. This is a text for the maintainers to complete. It isn't in force
and doesn't promise anything. When it is agreed, move the part between the lines to `SECURITY.md` in
the root, `docs` or `.github` folder. GitHub then shows it under the Security tab. uPortal-start needs one too, or a link.

## Choices to make first

| Choice | Options | Note |
| --- | --- | --- |
| Contact | GitHub's private vulnerability reporting, a mailing list with few members, or both | Private reporting has to be turned on in the repository's settings. A list needs an owner and at least two readers |
| Who reads reports | Names or roles of two or more people | Someone has to answer in holidays too |
| Supported versions | The latest 6.x only, or also 5.17 for a fixed time | 5.17 runs on other libraries, so a fix there is separate work |
| Time to confirm a report | 3, 5 or 10 working days | Choose a time that volunteers can keep |
| Time to a first assessment | 10 or 20 working days | |
| Time until publication | 90 days, or when a fix is released | |
| CVE numbers | Through GitHub advisories, or none | |
| Notice to universities | Before or with the release, and on which list | An early notice needs a closed list and rules for it |
| Scope | uPortal and uPortal-start, and which portlets | The portlets are separate projects |

---

# Security policy

## Supported versions

| Version | Security fixes |
| --- | --- |
| 6.x | **TO DECIDE** |
| 5.17.x | **TO DECIDE, with an end date** |
| Older | **TO DECIDE** |

## Report a vulnerability

Please don't open a public issue or pull request. Report it privately: **CONTACT TO DECIDE**.

Please include:

* the version of uPortal and uPortal-start
* the steps, or a small example, on a portal of your own
* what an attacker could do
* whether other people know about it

Don't test on a portal that you don't run, unless its university allows it. Don't send data of real
people.

## What happens next

1. We confirm that we got the report within **TIME TO DECIDE**.
2. You hear within **TIME TO DECIDE** whether we can repeat it and what the plan is.
3. We prepare a fix in private and tell you when it is ready.
4. We publish the fix with an advisory. We name you if you want that.

We ask you to wait with your own publication until **TIME TO DECIDE**.

**TO DECIDE: whether to say who maintains uPortal, and that there is no payment for reports**

## What isn't a vulnerability in uPortal

* A default for a demo listed in the [guide for a secure setup](secure-setup.md)
* A fault in a university's own skin, portlet or server. Please tell that university
* A fault in a library that uPortal doesn't reach. Tell us anyway if you aren't sure

---

## Before it takes effect

* Send a test report through the contact, and check that each reader gets it.
* Link the policy from the README, `docs/SUPPORT.md` and the page about contributing.
* Add a line about security fixes to the release steps in
  [RELEASE.md](../developer/other/RELEASE.md).
