# Passwords and encryption

The formats in which the portal stores passwords of local accounts and encrypts tokens and secrets,
and how to change them. It is for maintainers of `uPortal-security`, `uPortal-soffit` and
`uPortal-spring`. How to operate them is in [Passwords and keys of the
portal](../../sysadmin/secrets.md) and in the upgrade guide, under [New password
hashes](../../UPGRADING-6.0.md#new-password-hashes-and-no-jasypt) and [Tokens for
soffits](../../UPGRADING-6.0.md#tokens-for-soffits-are-encrypted-with-aes-256-gcm).

## Password hashes

`PortalPasswordServiceImpl` (`uPortal-security-core`) makes and checks the hashes in
`UP_PERSON_DIR.ENCRPTD_PSWD`, which has room for 256 characters. All formats hash the UTF-8 bytes of
the password in Unicode normal form C. An accented letter matches however it was typed.

| Stored text | Class | Content after the prefix |
| --- | --- | --- |
| `{pbkdf2-sha256-<iterations>}` | `Pbkdf2HashEncoder` | Hexadecimal: a salt of 16 bytes, then 32 bytes of PBKDF2 with HMAC-SHA-256 |
| `(SHA256)` | `DigestPasswordEncoder` | Base64 of a salt of 8 bytes and the digest: 1,000 rounds of SHA-256 over salt and password |
| `(MD5)` | `DigestPasswordEncoder` | Base64 of a salt of 8 bytes and the digest: one round of MD5 over salt and password |

New hashes have the first format and 118 characters. The other two are read.

The settings are in `portal.properties`:

* `org.apereo.portal.security.passwordHash.iterations`: from 600,000, the default and the number that
  OWASP advises, to 10,000,000. Any other value stops the portal at startup.
* `org.apereo.portal.security.passwordHash`: `pbkdf2`, or `sha256` for a site where another program
  reads the column and knows only the older formats. A later major release can remove `sha256`.

### Why it is built so

* **PBKDF2 has no length limit.** bcrypt was rejected because it uses only the first 72 bytes of a
  password, which is 24 Chinese characters. PBKDF2 also needs no further library.
* **The number of iterations is in the prefix**, so each stored hash can be checked after the
  setting changes. Spring Security's own id for its PBKDF2 defaults stands for another number, so
  uPortal has an id of its own.
* **A sign-in replaces a hash** of an older format or with fewer iterations (`isUpgradeNeeded`, then
  `ILocalAccountDao.upgradePasswordHash`). One `UPDATE` compares the old hash and stores the new
  one, so a password that changed in the meantime stays. The version of the account doesn't change,
  so an administrator who has the account open can still save the form. If the update fails, the
  sign-in goes on, and the next one tries again.
* **A refused password takes as long as making a new hash**, whatever is stored and also without an
  account. `spendTheRest` does the remaining work. Keep this when you change the class.
* **An empty password never matches**, and an unknown format is refused with a warning in the log.

### Add a format

1. Write a `PasswordEncoder` with a prefix of its own. Put each parameter that may change later into
   the prefix. Keep the text below 256 characters.
2. In `PortalPasswordServiceImpl`, add it to `validatePassword`, `spendTheRest` and
   `isUpgradeNeeded`. For new hashes, use it in `encryptPassword` and add a value to the enum
   `Format`.
3. Keep reading the formats that came before, because an account whose owner doesn't sign in keeps
   its hash.
4. Add a hash that another program made to the tests, and check the time of a refused sign-in.
5. Describe the stored text in the upgrade guide, for programs that read the column.

## Encrypted texts

| What | Class | Format | Key |
| --- | --- | --- | --- |
| Tokens for soffits | `JwtEncryptor`, `AesTextEncryptor` | JWE, `A256KW` and `A256GCM` | `org.apereo.portal.soffit.jwt.encryptionPassword` |
| Passwords that the portal keeps for portlets during a session | `PasswordBasedStringEncryptionService`, `AesTextEncryptor` | the same | `org.apereo.portal.portlets.passwordEncryptionKey` |
| `ENC(...)` in a properties file | `PropertyEncryptor`, `EncryptedProperties` | JWE, `PBES2-HS512+A256KW` and `A256GCM` | environment variable `UP_JASYPT_KEY` |
| All three, as uPortal 5 wrote them | `PasswordBasedTextEncryptor` | jasypt: Base64 of the salt and the encrypted text, `PBEWithMD5AndDES` by default | the same keys |

A JWE has four dots, and the Base64 text has none. `AesTextEncryptor.isEncryptedText` tells them
apart this way. jjwt, which signs the tokens, also makes the JWEs, so no further library is needed.

* **One random key per token.** An AES-GCM key may be used with at most 2^32 random IVs (NIST SP
  800-38D). With a key for each token, wrapped with the key from the password, that limit doesn't
  matter.
* **The key from the password is made once, at the start**, with 220,000 iterations of PBKDF2 with
  HMAC-SHA-512. This took 0.2 to 0.7 s on JDK 21. Then a token of 3,000 characters takes about 0.1
  ms.
* **The salt of that key is fixed** and has the purpose in it, such as `soffit-jwt`. The portal and
  the soffit have to make the same key without an exchange. Give a new use of `AesTextEncryptor` a
  purpose of its own.
* **Each `ENC(...)` value has a salt of its own**, because these values often are in a repository.
  jjwt refuses more than 300,000 iterations for this algorithm.
* **`global.properties` needs the format of jasypt.** The bundled portlets read this file with older
  classes of uPortal.
* **`encryptionFormat=uportal5`** makes the portal write the earlier format for soffits that are
  built with an older `uPortal-soffit-renderer`. Both sides read both. A later major release can
  drop it together with `PasswordBasedTextEncryptor`, once no stored value needs that class.

The other side fixes the algorithm in these places, so they can't change in uPortal alone:

* MD5 for uploads in `AwsS3DynamicSkinService`, which S3 expects
* RSA with PKCS #1 padding in `CasAssertionSecurityContext`, which CAS sends
* HMAC-SHA-1 in `ZeroLeggedOAuthInterceptor`, which OAuth 1.0 defines

## Tests and their fixtures

| Test | What it reads |
| --- | --- |
| `StoredPasswordHashesTest` | `jasypt-passwords.properties`, hashes that jasypt 1.9.3 made |
| `PasswordHashUpgradeTest`, `SimpleSecurityContextTest` | the replacement of a hash at sign-in |
| `PasswordBasedTextEncryptorTest` | `jasypt-texts.properties`, texts that jasypt 1.9.3 made |
| `AesTextEncryptorTest` | a key that OpenSSL made |
| `JwtEncryptorFormatTest` | a token that Node.js made |
| `PortalPropertySourcesPlaceholderConfigurerTest` | `ENC(...)` values in both formats |

Don't make these fixtures again with uPortal's own code. They prove that the code reads what other
programs wrote. To add a value, use jasypt 1.9.3 itself:

* Hashes come from `ConfigurablePasswordEncryptor` with a `SimpleDigesterConfig`: a salt of 8 bytes,
  and `MD5` with 1 iteration or `SHA-256` with 1,000.
* Texts come from `BasicTextEncryptor` and from `StandardPBEStringEncryptor` with its defaults. The
  lines with `tripledes` use `PBEWithMD5AndTripleDES` with 5,000 iterations. The lines with `aes`
  use `PBEWITHSHA256AND128BITAES-CBC-BC` of Bouncy Castle.

The passwords, keys and texts in the files are made up. They cover cases where implementations
differ, such as an empty text or one that fills a cipher block. Others have accented letters as one
character and as two, or a character outside of the Basic Multilingual Plane.
