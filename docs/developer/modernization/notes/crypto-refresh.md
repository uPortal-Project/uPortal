<!-- markdownlint-disable -->

# Current cryptography settings

Branch `feat/crypto-refresh-2` in uPortal and uPortal-start, from the integration branches at
`6a0b416977` and `a570f5e5b`. Facts from outside were looked up on 2026-12-26.

## 1. Password hashes

6.0 writes `{pbkdf2-sha256-600000}`, then a salt of 16 bytes and 32 bytes of PBKDF2 with
HMAC-SHA-256, in hexadecimal. It reads this, `(SHA256)` and `(MD5)`. 5.17 writes `(SHA256)` and reads
`(SHA256)` and `(MD5)`.

* **The cost.** The [OWASP Password Storage Cheat
  Sheet](https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html) advises
  600,000 iterations for PBKDF2 with HMAC-SHA-256. So the default stays.
* **The setting.** `org.apereo.portal.security.passwordHash.iterations`, from 600,000 to 10,000,000.
  A lower number than OWASP's isn't useful, and the highest one takes several seconds.
* **Any count is read.** The count is in the name of the hash. A sign-in replaces a hash with fewer
  iterations than the setting, and keeps one with more.
* **The time of a refused sign-in** is that of one new hash, whatever is stored. The password service now
  does this itself. A value with an unknown format is refused like a wrong password, with a warning in the
  log. Before, it ended the sign-in with an error.

### 5.17

A site can go back from 6.0 to 5.17 without new passwords if 5.17 reads the new hash. It needs the change on
the branch `fix/read-newer-password-hashes`, which both repositories have. The change adds a third format to
`PortalPasswordServiceImpl.validatePassword`, with the JDK's `PBKDF2WithHmacSHA256`, for any count up to
10,000,000. 5.17 still writes `(SHA256)`. The CAS server of uPortal-start 5
(`PersonDirAuthenticationHandler`) gets the same. The tests use hashes that 6.0 made, with 600,000 and
700,000 iterations, an empty password, and one with an accent in both forms. They fail without the
change.

## 2. Tokens for soffits

They had the format of jasypt. Now
`AesTextEncryptor` makes a JWE with jjwt, which uPortal already uses to sign the tokens.

* **A256KW and A256GCM.** Each token has a random key of its own, wrapped with the key from the
  password. SP 800-38D allows 2^32 random IVs for one key. With a key for each token
  the limit doesn't matter. One key for all tokens could pass it on a large portal.
* **The key** is PBKDF2 with HMAC-SHA-512 and 220,000 iterations, OWASP's number. It is made once, at
  the start. The salt is fixed, because the portal and the soffit have to make the same key without
  an exchange. It has the purpose in it.
* **Time.** Encrypting and decrypting a token of 3000 characters takes about 0.1 ms, and took 0.3 ms
  (5000 rounds on JDK 21). The key takes 0.2 to 0.7 s at the start. A token of 3000 characters goes from
  4024 to 4139.
* **The new format is the default.** Soffits with an older `uPortal-soffit-renderer` can't read it, so
  UPGRADING tells sites to rebuild them first or to set
  `org.apereo.portal.soffit.jwt.encryptionFormat=uportal5`. Both sides read both formats.

**The bundled portlets.** Read from the deployed web applications: NotificationPortlet 4.8.4 has
`uPortal-soffit-renderer` 5.17.5, but uses only `SoffitApiPreAuthenticatedProcessingFilter`, for the ID token,
which is signed and not encrypted. WebProxyPortlet 2.4.1 has `uPortal-soffit-core` 5.17.3 in its libraries and
doesn't use it. The data files have no soffit. The quickstart works without `uportal5`.

`AesTextEncryptorTest` checks the key against one that OpenSSL made, and `JwtEncryptorFormatTest` reads a whole
token that Node.js made.

## 3. Redis, Valkey and mail over TLS

* **Redis.** The settings are in the README of `uPortal-session`. PEM files, as Redis and Kubernetes
  have them. The host name is always checked. `RedisTlsTest` has a small TLS server in the JVM: it
  refuses a certificate that isn't trusted or is for another host, and sends the portal's own. With
  the check of the host name left out on purpose, the test of the other host failed.
* **Mail.** `PortalMailSender` adds STARTTLS, a user name and a password. `MailServerTlsTest` uses
  GreenMail.

## 4. Secrets and encrypted property values

* **Jasypt.** The last release is 1.9.3 of May 2019. Its repository was archived on 2025-11-07.
  `jasypt-spring-boot` is maintained, but it is for Spring Boot and builds on jasypt. uPortal has its
  own reader of jasypt's format, so nothing depends on jasypt, except uPortal-start's
  `perf.gradle`, which this branch changes.
* **Environment variables** already replaced settings, through Spring. A test keeps that, and
  `docs/sysadmin/secrets.md` advises them first. The bean `propertyResolver` doesn't see them. The page
  lists the settings that this affects.
* **`UP_SECRETS_DIR`** has one file for each setting, as Kubernetes and Docker mount secrets. The test
  has the links and hidden directories that Kubernetes makes. A file replaces a properties file also when a
  cluster is set. Spring would replace `${...}` in a value. The reader puts Spring's escape character in
  front of it. A test compares 2000 random values in each way that the portal reads a property. For `#{` there is
  no such escape, and the portal refuses it with the name of the file.
* **New `ENC(...)` values** are JWEs with `PBES2-HS512+A256KW` and `A256GCM`. jjwt makes them, so there is
  no new library, and other JOSE tools can read them. Each value has a salt of its own, because these
  values often are in a repository. The tokens for soffits can't have that at a fair price.
  220,000 iterations are OWASP's number. jjwt refuses more than 300,000 for this algorithm.
* **`global.properties` keeps the old format.** The bundled portlets read it with their own
  `uPortal-spring` 5.1 to 5.17.7 and `UP_JASYPT_KEY`, and know only jasypt's format. They don't read
  `UP_SECRETS_DIR` either. The docs say so. New portlet releases would have to come first.
* **The passwords that the portal keeps for portlets** during a session are encrypted with
  `AesTextEncryptor` too.

## 5. TLS

`docs/sysadmin/tls.md`. A small server with the Tomcat 11.0.30 of uPortal-start ran on both JDKs, with
Node.js 22 (OpenSSL 3.5) as the client, and the JDKs were clients of a Node.js server:

| Offered | Java 21.0.13 | Java 25.0.5 |
| --- | --- | --- |
| X25519MLKEM768 only, to Tomcat | refused | accepted |
| X25519 only, to Tomcat | accepted | accepted |
| TLS 1.1, to Tomcat | refused | refused |
| TLS 1.0, to Tomcat | refused | refused |
| Java as the client of a server with X25519MLKEM768 only | refused | accepted |
| Java as the client of a server with X25519 only | accepted | accepted |
| `jdk.tls.namedGroups` with SecP384r1MLKEM1024 | not tried | accepted |

In Tomcat's `groups`, `X25519` in capitals was ignored with a warning, and `x25519` worked. Colons
between the names didn't work.

## 6. Other places

| Use | Algorithm | Stays because |
| --- | --- | --- |
| `AwsS3DynamicSkinService`, checksum of an upload | MD5 | S3 expects it |
| Names of aggregated skin files | MD5 | They name the content |
| `DistributedLayoutManager`, cache key | `java.util.Random` | It only has to differ from the last one |
| `CasAssertionSecurityContext`, password from CAS | RSA with PKCS #1 padding | CAS sends this format |
| `ZeroLeggedOAuthInterceptor`, signature | HMAC-SHA-1 | OAuth 1.0 defines it |
| `PasswordBasedTextEncryptor` | The format of jasypt | It reads stored values |
| Demo accounts and `perf.gradle` | `(MD5)` hashes | 5.17 reads them too. A sign-in replaces them |

## Proposed LOG rows

* MOD-I865 (Security): the number of iterations of a password hash was fixed. **Fixed**: a setting, from
  600,000 up.
* MOD-I866 (Security): uPortal 5.17 can't read the hashes of 6.0, so a site can't go back without new
  passwords. **Fixed** for 5.17 and its CAS server on the
  branch `fix/read-newer-password-hashes`.
* MOD-I867 (Soffit): the tokens for soffits had the format of jasypt. **Fixed**: AES-256-GCM. A soffit with an
  older renderer needs a new build or the setting `uportal5`.
* MOD-I868 (Sessions): the connection to Redis had no setting for TLS or a user name. **Fixed.**
* MOD-I869 (Mail): the portal couldn't use STARTTLS or sign in to a mail server. **Fixed.**
* MOD-I870 (Configuration): secrets couldn't come from files, and `ENC(...)` had only the format of jasypt. **Fixed.**
* MOD-I618: `perf.gradle` no longer uses jasypt. **Fixed.**
* MOD-I871 (Docs): no page said what TLS a portal has on Java 21 and 25. **Added.**

## Later

* A later major release can drop `uportal5` and the reader of jasypt's format.
* The bundled portlets can read the new `ENC(...)` values and `UP_SECRETS_DIR` once their releases use
  uPortal's 6.0 classes.
