# FindSecBugs rules for the Jakarta names

FindSecBugs 1.14.0 lists some sinks and sources of Jakarta EE by class name, under their `javax`
names only. The files here are the entries of its own files with the `jakarta` names. Methods that
Servlet 6 removed are left out. The root `build.gradle` gives the files to every SpotBugs task.

| File | Used for |
| --- | --- |
| `java-ee.txt` | what a request returns, for every rule that follows data from a request |
| `el.txt` | `EL_INJECTION` |
| `requestdispatcher-file-disclosure.txt` | `REQUESTDISPATCHER_FILE_DISCLOSURE` |
| `response-splitting.txt` | `HTTP_RESPONSE_SPLITTING` |
| `smtp.txt` | `SMTP_HEADER_INJECTION` |
| `sql-jpa.txt` | `SQL_INJECTION_JPA` |
| `trust-boundary-violation-*.txt` | `TRUST_BOUNDARY_VIOLATION` |
| `xss-servlet.txt` | `XSS_SERVLET`, for `sendError` and `ServletOutputStream` |

`XSS_JSP_PRINT` doesn't need a file here. It only looks at compiled JSPs, and uPortal's build doesn't
compile its JSPs.

The `javax` names that uPortal doesn't use have no `jakarta` entry here: the JAX-RS annotations,
`DatatypeConverter.printHexBinary`, compiled JSPs, Wicket and Dropwizard. The detector for Struts forms
has the `javax` names in its code, so a file can't add them.

## Check a new FindSecBugs release

Delete this directory and its block in `build.gradle` when a FindSecBugs release knows the Jakarta
names. A passing build doesn't show that. Without the files most of the faults below aren't found, and
an unused entry of the baseline doesn't fail `spotbugsMain`. So check it with faults:

1. Remove the directory and the block, and update FindSecBugs.
2. Add a class with the faults of the first table to `uPortal-web`, and one with the faults of the
   second table to `uPortal-portlets`. Don't commit them.
3. Run `./gradlew :uPortal-web:spotbugsMain :uPortal-portlets:spotbugsMain --continue`.
4. When every fault is reported with the priority in the tables, the files can go. Otherwise restore
   them.

In `uPortal-web`, a request parameter as:

| Fault | Priority | Without the files, in 1.14.0 |
| --- | --- | --- |
| the path of a `RequestDispatcher` | high | not found |
| a value in `addHeader` (`HTTP_RESPONSE_SPLITTING`) | medium | not found |
| the name of a session attribute | medium | not found |
| the message of `sendError` (`XSS_SERVLET`) | high | not found |
| text for `ServletOutputStream.print` | high | not found |
| text for `PrintWriter.write` | high | medium |
| a file name (`PATH_TRAVERSAL_IN`) | high | medium |
| a URL to open, from a request header (SSRF) | high | medium |

A parameter as the value of a session attribute is found with low confidence only. The build reports
medium and high, so it isn't in the table.

In `uPortal-portlets`, which has JPA and mail, a request parameter in:

| Fault | Priority | Without the files, in 1.14.0 |
| --- | --- | --- |
| `createQuery`, with and without a class, and `createNativeQuery` (`SQL_INJECTION_JPA`) | medium | not found |
| `setSubject` and `addHeader` of a `Message`, `setSubject` of a `MimeMessage` (`SMTP_HEADER_INJECTION`) | high | not found |
| `createValueExpression` (`EL_INJECTION`) | high | not found |
