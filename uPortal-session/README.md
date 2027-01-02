# uPortal Session

The purpose of this submodule is to allow Spring Session to be optionally used 
in order to provide support for web session clustering, replication, and 
failover.

Spring Session provides the capability to store web sessions external to the 
Servlet container (Tomcat).  While Spring Session supports several storage 
options, uPortal Session currently only supports using Redis.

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

The 'org.apero.portal.session.redis.mode' property should be set to one of these values.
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
- org.apereo.portal.session.redis.password
- org.apereo.portal.session.redis.database
- org.apereo.portal.session.redis.skipconfigcommand (see below)


## Notifications about ended sessions

Redis tells the portal when a session ends, if its parameter
`notify-keyspace-events` allows it.  The parameter needs the letters `E`, `g`
and `x`, so `Egx` is enough.  `A` stands for `g`, `x` and others, so `AKE` works
too.  At the start, the portal adds the missing letters with the command
`CONFIG`.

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
