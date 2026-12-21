## Error monitoring (Sentry)

Unexpected errors are sent to MOJ's Sentry, project
[`laa-ccms-caab`](https://ministryofjustice.sentry.io/projects/laa-ccms-caab/) (team
`laa-pui-modernisation`). Sign in with GitHub SSO at
<https://sentry.io/auth/login/ministryofjustice/>. See
[MOJ's Sentry guide](https://cloud-optimisation-and-accountability.justice.gov.uk/documentation/operations-engineering-legacy/operations-engineering-user-guide/managing-alerting/sentry.html#sentry-io)
for quotas, rate limits and personal data.

### What triggers an event

Uncaught exceptions, and any log call at `ERROR` (through the Logback integration). Tracing,
profiling and Sentry's logs product are off.

### What is sent

Anyone in MOJ's Sentry organisation can read the project, so
[`SentryEventScrubber`](../src/main/java/uk/gov/laa/ccms/caab/logging/SentryEventScrubber.java)
applies the production log rules to every event before it leaves the application:

| Sent | Removed |
|---|---|
| Exception types and stack traces | Exception messages (kept as `HTTP <status>` for a failed API call) |
| Log message templates that have arguments | Log message arguments, and messages with no arguments |
| Request method | URL, query string, headers, cookies, body, transaction name |
| `request_id` tag, to find the matching log lines | User, IP address, session, breadcrumbs, extras, every other tag and context |
| Environment, release, server name, and the `app`, `os`, `runtime` and `trace` contexts (application, JVM and OS versions, trace id) | |

`send-default-pii` is `false`, and the Sentry project has server-side data scrubbing on and IP
storage off as a second safety net. This is recorded in CAAB's DPIA: sending more, or turning on
tracing, needs agreeing with the cyber security team first.

### Configuration

| Setting | Source |
|---|---|
| `SENTRY_DSN` | Each environment's UI secret in AWS Secrets Manager, mirrored by External Secrets and passed by the helm chart. Unset means Sentry is off, which is the default locally. |
| `SENTRY_ENVIRONMENT` | The helm release name (`development`, `test`, `preprod`, `production`, or a feature-branch release). Defaults to `local`. |
| Release | `laa-ccms-caab@<version>`, from `spring.application.version` |

The DSN has a rate limit in the project's Client Keys settings, because the monthly quota is
shared by every MOJ team. Add an inbound filter there for errors we agree to ignore, rather than
silencing them in code.

### Trying it locally

Set `SENTRY_DSN` to the project's DSN and run the application. Events arrive with the environment
`local` (unless `SENTRY_ENVIRONMENT` is set); resolve them in Sentry afterwards.
