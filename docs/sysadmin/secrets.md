# Passwords and keys of the portal

The portal needs some secrets, such as the password of its database and the keys for soffits.
[The guide for a secure setup](../audit/secure-setup.md#secrets) lists them. This page says where to put
them. The ways are in the order that we advise.

## 1. An environment variable

A setting in `portal.properties`, `uPortal.properties` and the other files can also come from an environment
variable. Write the name in capitals with `_` for each dot and hyphen:

| Setting | Environment variable |
| --- | --- |
| `hibernate.connection.password` | `HIBERNATE_CONNECTION_PASSWORD` |
| `org.apereo.portal.soffit.jwt.signatureKey` | `ORG_APEREO_PORTAL_SOFFIT_JWT_SIGNATUREKEY` |

The portal takes the environment variable, also when a file has the setting. In Kubernetes, take its value from a secret with
`secretKeyRef`. In Amazon ECS, use `secrets` in the container definition. The portal reads it once, at the
start, so restart the portal after a change.

These settings are read in another way and don't look at the environment. Use a file for them:

* the user name and password of a learning record store (`org.apereo.portal.tincan-api.*`)
* the user names, passwords and keys of `BasicAuthInterceptor` and `ZeroLeggedOAuthInterceptor`
* names that start with `cache.region.`

## 2. A file for each secret

Put each secret in a file of its own. The file has the name of the setting, and its content is the value in
UTF-8. Give the directory to the portal in the environment variable `UP_SECRETS_DIR`:

```console
$ ls /run/secrets/uportal
hibernate.connection.password
org.apereo.portal.soffit.jwt.signatureKey
$ export UP_SECRETS_DIR=/run/secrets/uportal
```

This is how Kubernetes mounts a secret as a volume. The names of settings are allowed as keys of a
Kubernetes secret:

```yaml
apiVersion: v1
kind: Secret
metadata:
  name: uportal
stringData:
  hibernate.connection.password: "..."
  org.apereo.portal.soffit.jwt.signatureKey: "..."
```

* The value in such a file replaces the one in a properties file, also when the properties file has a value
  for the portal's cluster (`UP_CLUSTER`). An environment variable replaces both.
* In a cluster, a file `<cluster>.<setting>` replaces the file `<setting>`, as in a properties file.
* One line break at the end of the file isn't part of the value.
* Files whose names start with a dot, and directories, are left out.
* The content is the value as it is. `${...}` in it isn't replaced. The portal doesn't start if a value has the
  characters `#{`, and the error has the name of the file.
* A file that isn't UTF-8 text, such as a keystore, is left out. The portal logs a warning with its name.
* The portal logs the names of the settings that it found, without their values. It doesn't start if it can't
  read the directory.
* It reads the files at the start only.

The bundled portlets don't read this directory. They need some settings of `global.properties` too, such as
the database password. Use an environment variable for those, or leave them in that file.

`UP_JASYPT_KEY` and `UP_SECRETS_DIR` themselves have to be environment variables.

## 3. An encrypted value in a properties file

Use this when a secret has to stay in a properties file, such as one in a Git repository. The value is then
`ENC(...)`, and the portal gets the key from the environment variable `UP_JASYPT_KEY`. The key is again a
secret that you have to keep somewhere else, so this only helps if few people and servers have it.

Encrypt a value with the portal's own class. It asks for the value and doesn't show it. In uPortal-start:

```console
$ read -rs UP_JASYPT_KEY && export UP_JASYPT_KEY    # type your key, a long random value
$ java -cp ".gradle/tomcat/webapps/uPortal/WEB-INF/lib/*" \
    org.apereo.portal.spring.context.support.PropertyEncryptor
```

The result goes into the file as it is:

```properties
hibernate.connection.password=ENC(eyJwMmMiOjIyMDAwMCwi...)
```

**Use the new values in `uPortal.properties` only, not in `global.properties`.** The bundled portlets read
`global.properties` too, with an older version of uPortal's classes. They know only the values that jasypt made.
With a new value there, they can't connect to the database. Keep the old value in `global.properties`, or
use an environment variable.

The value is a JWE (RFC 7516) with the algorithms `PBES2-HS512+A256KW` and `A256GCM`: AES-256 with a key made
from yours with 220,000 iterations of PBKDF2 and a random salt. Each value takes a fraction of a second at the
start.

Values that you made with jasypt for uPortal 5 can still be read, with the same key. The portal logs the
names of the properties that have one. To replace one in `uPortal.properties`, encrypt it again as above.

`ENC(...)` works in properties files and in the files of `UP_SECRETS_DIR`. It doesn't work in environment
variables.
