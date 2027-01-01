# uPortal Session

The purpose of this submodule is to allow Spring Session to be optionally used 
in order to provide support for web session clustering, replication, and 
failover.

Spring Session provides the capability to store web sessions external to the 
Servlet container (Tomcat).  While Spring Session supports several storage 
options, uPortal Session currently only supports using Redis.

Valkey works too, with the same settings.  The end-to-end tests of uPortal-start
ran against one server each of Redis 7.2.17 and Valkey 9.2.2.

## Enabling

The use of Spring Session is optional.  By default, it is disabled.  In order 
to enable it, use the following environment variable or system property with 
the value of 'redis':

- environment variable:  ORG_APEREO_PORTAL_SESSION_STORETYPE
- system property:  org.apereo.portal.session.storetype

Note that an application property was not used because at the time of servlet 
context initialization, the application properties are not available for use.

## Redis Connection Config

### Mode

There are three modes supported for connecting to Redis:
- cluster
- sentinel
- standalone

The 'org.apereo.portal.session.redis.mode' property should be set to one of these values.
If the property is not found, then the value of 'standalone' will be used by 
default.

#### Cluster

When using cluster mode, the following properties should be used:

- org.apereo.portal.session.redis.cluster.nodes
- org.apereo.portal.session.redis.cluster.maxredirects

#### Sentinel

When using sentinel mode, the following properties should be used:

- org.apereo.portal.session.redis.sentinel.master
- org.apereo.portal.session.redis.sentinel.nodes

#### Standalone

When using standalone mode, the following default values will be used:

- host: 127.0.0.1
- port: 6379

These can be overwritten by using the following properties:

- org.apereo.portal.session.redis.host
- org.apereo.portal.session.redis.port

#### Additional Config

The following properties can optionally be used to additionally configure the 
Redis connection:

- org.apereo.portal.session.redis.timeout
- org.apereo.portal.session.redis.username (a user of the server's ACL)
- org.apereo.portal.session.redis.password
- org.apereo.portal.session.redis.database
- org.apereo.portal.session.redis.skipconfigcommand (see below)

#### TLS

Sessions hold personal data.  Use TLS when the server is on another computer.
Without it, the portal logs a warning at the start.

- org.apereo.portal.session.redis.tls.enabled: `true` to connect with TLS.  All
  nodes of a cluster, and Sentinel too, then need TLS.
- org.apereo.portal.session.redis.tls.ca: a PEM file with the certificates to
  trust.  Without it, the portal trusts what the JVM trusts.
- org.apereo.portal.session.redis.tls.certificate and
  org.apereo.portal.session.redis.tls.key: PEM files with the portal's own
  certificate and its key (PKCS #8), if the server asks for one.  A key with a
  password needs org.apereo.portal.session.redis.tls.key.password.

The portal checks that the certificate of the server is valid and is for the
host name in the settings.  No setting turns this off.  A cluster tells the
portal the addresses of its nodes, so their certificates have to be for those
addresses.  With `cluster-preferred-endpoint-type hostname` the nodes give their
names.

A server for such a portal could start like this:

    valkey-server --port 0 --tls-port 6379 --tls-cert-file server.crt \
        --tls-key-file server.key --tls-ca-cert-file ca.crt --tls-auth-clients no

## Notifications about ended sessions

Redis tells the portal when a session ends, if its parameter
`notify-keyspace-events` allows it.  The parameter needs the letters `E`, `g`
and `x`, so `Egx` is enough.  `A` stands for `g`, `x` and others, so `AKE` works
too.  At the start, the portal adds the missing letters with the command
`CONFIG`.  It checks them again every 30 seconds, because Redis forgets them
when it restarts.  Sessions that end before that check are not reported.  In a
cluster, the check needs all nodes: while one can't be reached, the portal
doesn't set the letters on the others either.

A node of a cluster reports only the sessions that it has.  So the portal has
one more connection to each master.  It looks for new masters every 30 seconds.
After a replica has taken over, it can miss the sessions of that node that end
within the first minute.  If you limit the commands of the portal's Redis user,
allow `EXISTS`, which this needs.

If your overlay has a connection factory of its own for the cluster:

- With Lettuce, switch on its topology refresh.  Otherwise the portal doesn't
  see new masters.
  Don't read from replicas, or the portal can miss the end of a session.
- With Jedis, the portal listens to one node only.  It doesn't hear when a
  session of another node ends.

Many hosted services refuse `CONFIG`.  The portal then doesn't start, and the
error names the setting for this case:

1. Set `notify-keyspace-events` to `Egx` in the settings of the service.
2. Set this property in `uPortal.properties`:

       org.apereo.portal.session.redis.skipconfigcommand=true

The portal then doesn't send `CONFIG`.  It can't check the parameter either, so
it logs a warning at each start.  The property is `false` by default.

Do step 1 too.  Without the parameter, sign-in and sign-out work, and the time
limit of a session stays the same.  But the portal doesn't notice when a session
ends.

### Hosted services

This is from the documentation of the providers in December 2026.  We haven't
tested uPortal with these services.

| Service | `CONFIG` | `notify-keyspace-events` |
| --- | --- | --- |
| Amazon ElastiCache for Redis OSS, with nodes | refused | In a parameter group of your own. The default groups can't be changed. |
| Amazon ElastiCache Serverless | not documented | Not possible, because AWS doesn't support these notifications there. |
| Amazon MemoryDB | refused | In a parameter group of your own. Listed for Redis OSS 6 only. |
| Azure Cache for Redis | refused | In the advanced settings, for Standard and Premium only. Microsoft retires the service on September 30, 2028. |
| Google Cloud Memorystore for Redis, for Valkey and for Redis Cluster | not documented | In the configuration of the instance. |
| Redis Cloud | allowed for this parameter | The portal sets it. |

If the documentation doesn't say whether `CONFIG` is refused, start the portal
without the property first.  The error tells you if you need it.

Ask the provider about ElastiCache for Valkey and Azure Managed Redis.  For the
first, the documentation doesn't say whether `CONFIG` is refused.  For the
second, one page says that there are no such notifications, and the command
line tool has an option for them.

## Sessions that never time out

A user with a MAX_INACTIVE permission of -1 has a session that never times out.
Redis keeps such a session until the user signs out, or for a year after its
last request, also when the portal restarts.  Allow for these sessions when you
choose the memory of the Redis server.

## Limits

With sessions in Redis, some things differ from sessions in Tomcat:

- The session cookie of the portal is `SESSION`, not `JSESSIONID`.
- Only a session attribute that is set gets stored.  Code that changes an
  object in the session has to call `setAttribute` again.  Tomcat's session
  replication needs this, too.
- Each attribute has to be serializable.  One that isn't loses all changes
  that a request made to the session.
- Only the portal's own session is in Redis.  A portlet from another web
  application has its session in the memory of that Tomcat, under the same id.
  It is gone after a restart and on another node.  Use sticky sessions when you
  have more than one node.
- A web application of a portlet can have servlets of its own.  When the
  browser calls such a servlet, it doesn't see the portlet's session.
  Uploading an attachment in Simple Content fails for this reason.
- When one browser sends another layout change within about 50 ms, only one of
  them is kept, although both are answered as saved.  In Tomcat they wait for
  each other.
