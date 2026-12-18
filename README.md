
[![Ministry of Justice Repository Compliance Badge](https://github-community.service.justice.gov.uk/repository-standards/api/laa-ccms-caab/badge)](https://github-community.service.justice.gov.uk/repository-standards/laa-ccms-caab)

# laa-ccms-caab-ui

## Local setup

### First time setup

Please follow [first time setup](docs/first-time-setup.md).

### 1. Run dependencies

This application depends on the following docker containers being run when running locally:
- OIDC Mock Server
- Wiremock
- ClamAV
- LocalStack
- Mock Contracts
- SOA proxy (only when running the SOA gateway, PUI or the connector locally against SOA dev)

```shell
docker-compose --compatibility -p laa-ccms-caab-development up -d
```

Authentication is via OIDC. Locally this runs against the
[OIDC mock server](https://github.com/ministryofjustice/laa-oidc-mock-server) started by
docker-compose - sign in as `provider.user@provider.com` / `password`. No further configuration is
needed. See [authentication](docs/authentication.md) for how a signed-in identity is turned into a
CCMS user, and for running against a real EntraID tenant instead.

Run the APIs locally. If you wish to use the APIs running in the DEV environment, you can make use of the `secret` profile
by placing the `application-secret.yml` file in `./src/main/resources/`.

A `application-secret.yml` file can be provided by another developer on 
the [team](https://github.com/orgs/ministryofjustice/teams/laa-ccms-devs).

### 2. Connect to the development EBS database and SOA instance

Start the SSO sessions set up in the first time setup.

### 3. Run the application

The application can be run in one of the following ways. As above, add `secret` to the list of profiles if you are using the APIs in dev.

#### Terminal

```shell
./gradlew bootRun --args='--spring.profiles.active=local'
```

#### IntelliJ

Create a new run configuration for `CaabApplication`, and set the spring profile to `local`.

### 4. Run tests

Unit tests (also included in `build`)

```shell
./gradlew test
```

Integration tests

```shell
./gradlew integrationTest
```

The registration container regression uses real HTTP cookies, the production `/civil` context
and idle-session settings, and the production session filter and registration interceptor.
It checks canonical address refresh, rejection before form binding, concurrent MVC session
write-back, asynchronous redispatch, and error recovery. Downstream services are substituted;
the production address and registration-reset controllers are used, with test handlers holding
synchronous/asynchronous requests through MVC. Authentication is excluded, and the Secure cookie flag is disabled
for local HTTP. It does not validate a replicated session store or keyboard/screen-reader behaviour.

```shell
./gradlew integrationTest --tests '*ClientRegistrationContainerIntegrationTest'
```

#### Confirmed-address accessibility

Confirmed lookup fields remain disabled. If an address fails validation, its error-summary links
focus an enabled recovery section outside the disabled fieldset. Use **Change address** or
**Enter address manually** to correct it.

In create-client registration, selecting a lookup result only creates a candidate. **Next**
restores the selected result and applies both application address rules and Jakarta Bean
Validation before saving it. A failed validation leaves any previously saved address unchanged.
Returning to the summary through browser history submits only the saved address, never an
uncommitted replacement. Final submission revalidates the saved address; a missing or invalid
address returns the user to the address page with a review message, preserving any current
candidate. Select **Next** successfully before submitting again.

In edit-client address lookup, revisiting or submitting an old results page redirects to address
details when the flow or usable results are missing. Recovery preserves the current draft, pending
selection and search terms without repeating the address lookup. The address-details page applies
any pending selection to the draft; the committed client address remains unchanged until confirmation.
This applies to both application and amendment journeys, including non-root context paths.

Run the focused regression checks:

```shell
./gradlew test \
  --tests '*ClientAddressJourneyTest' \
  --tests '*AddressFragmentsRenderTest' \
  --tests '*ClientAddressDetailsControllerTest' \
  --tests '*ClientAddressDetailsSearchControllerTest' \
  --tests '*ClientSummaryControllerTest' \
  --tests '*ClientSummaryRenderTest' \
  --tests '*CreateClientRegistrationOwnershipTest' \
  --tests '*ClientAddressDetailsValidatorTest' \
  --tests '*EditClientAddressDetails*Test' \
  spotlessCheck checkstyleMain checkstyleTest
```

For a local UI regression, save a valid address and reach the summary, then change the address
using a controlled lookup response (for example, a 36-character `BUILDING_NAME`, or a
`THOROUGHFARE_NAME` containing double spaces). Select it and press **Next**. After the error,
use browser Back to return to the cached summary: it must still show the previous saved address,
and submitting must use that address. A fresh summary GET must also show the saved address.
Correct the candidate through manual entry and successfully select **Next**; the summary must
then show the corrected address. Missing/invalid saved-address recovery, including direct
summary POSTs, is covered by the summary controller and journey regression tests without relying
on the live lookup API returning invalid data.

Choosing **No fixed abode**, or continuing for a vulnerable client, clears unused address fields
before baseline text and Jakarta validation for both **Next** and **Find address**. Discarded
manual-entry values must not leave errors on fields that the exempt component no longer displays.
Binding errors on retained input still prevent saving, leaving any previously saved address unchanged.
Flow action and vulnerability metadata are restored from the registration rather than bound from
hidden fields. Lookup submissions validate the restored selected address, not discarded posted fields.
The same text-validation baseline also checks the committed address before final submission.

With GOV.UK JavaScript initialized, activate each address error-summary link using the keyboard.
Check that `document.activeElement.id` is `confirmed-address-errors`, the selected-address heading
and associated errors are announced by a screen reader, and Tab reaches the enabled recovery links.
Repeat with multiple errors and a non-root context path; manual-entry errors should still focus
their editable fields.

### 5. Styling

This project uses [spotless](https://github.com/diffplug/spotless) and [checkstyle](https://checkstyle.sourceforge.io/) to manage styling. The `spotlessCheck` task will scan for styling issues during `build`. Run the following command to fix styling issues automatically.

```shell
./gradlew spotlessApply
```

## Logging

How the deployed service is monitored, who is alerted, and how to check its health and find its logs:
see [Monitoring and alerting](docs/monitoring.md).

The service writes its console logs as [Elastic Common Schema (ECS)](https://www.elastic.co/docs/reference/ecs)
JSON, in line with the LAA monitoring and logging guardrail. This is configured under
`logging.structured` in [`application.yml`](./src/main/resources/application.yml); there is deliberately no
`logback-spring.xml`, as one would override this configuration.

Unexpected errors also go to Sentry; see [Error monitoring](docs/error-monitoring.md).

### Running locally

The `local` profile (see [Run the application](#3-run-the-application)) switches structured logging off in favour of a readable console pattern, which
still carries the `[traceId,spanId,sessionID]` of the current request:

```shell
./gradlew bootRun --args='--spring.profiles.active=local'
```

```text
2026-10-01T23:48:49.842+01:00 DEBUG 12345 --- [omcat-handler-0] [6abee351946ef81007d2479ebb8f5c32,07d2479ebb8f5c32,9f5de6e6-b841-4398-932d-d95fb651748c] o.s.security.web.FilterChainProxy        : Securing GET /home
```

### Structured (ECS) output

With any other profile, each log event is a single line of JSON. For example (formatted for
readability):

```json
{
  "@timestamp": "2026-10-01T22:48:43.496838Z",
  "log": {
    "level": "DEBUG",
    "logger": "org.springframework.security.web.FilterChainProxy"
  },
  "process": {
    "pid": 12345,
    "thread": {
      "name": "tomcat-handler-0"
    }
  },
  "service": {
    "name": "laa-ccms-caab",
    "version": "1.4.2",
    "environment": "dev",
    "node": {
      "name": "laa-ccms-caab-ui-6f9b8c7d5-k8j3h"
    }
  },
  "message": "Securing GET /home",
  "traceId": "6abee34b8510dcb8f0786f6befb45288",
  "spanId": "f0786f6befb45288",
  "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c",
  "tags": [
    "COMMONS-LOGGING"
  ],
  "ecs": {
    "version": "8.11"
  }
}
```

| Field                 | Source                                                                                   |
|-----------------------|------------------------------------------------------------------------------------------|
| `service.name`        | `spring.application.name`                                                                |
| `service.version`     | The Gradle project version, substituted for `@version@` in `application.yml` at build time |
| `service.environment` | The active Spring profiles (`SPRING_PROFILES_ACTIVE`), or `default` when none is set     |
| `service.node.name`   | The `HOSTNAME` environment variable, which is the pod name in Kubernetes                 |
| `traceId`, `spanId`   | Micrometer Tracing (Brave), for log events written while a request is being handled      |

### Log levels

| Environment variable   | Logger                | Default |
|------------------------|-----------------------|---------|
| `ROOT_LOGGING_LEVEL`   | root                  | `info`  |
| `SPRING_LOGGING_LEVEL` | `org.springframework` | `info`  |
| `APP_LOGGING_LEVEL`    | `uk.gov.laa.ccms.caab` | `info`  |

## Contributing
Follow the [contribution guide](./CONTRIBUTING.md) to make code changes.

### Request correlation and verification

`sessionID` is a generated opaque logging ID, never the authentication session cookie.
Requests with an existing HTTP session reuse its logging ID; stateless requests get a new ID
without creating a session. It is scoped to this service and is not propagated downstream.
`traceId` and `spanId` are supplied by Micrometer while a request is handled; startup logs
have no request correlation. The local pattern includes all three fields.

Run the focused checks with `./gradlew test --tests '*LoggingAcceptanceTest' --tests '*SessionCorrelationFilterTest'`.
They use synthetic requests to verify the captured console output.
Do not enable request payload or SQL bind parameter logging with real personal data.

Async MVC redispatches reuse the request logging ID. Micrometer context propagation and
`spring.reactor.context-propagation=auto` carry only `sessionID` across Reactor callbacks;
trace/span fields remain managed by tracing. Each scope restores its previous MDC values.

Correlation is reapplied for container `ERROR` dispatches as well as `REQUEST` and `ASYNC`.
If a session is concurrently invalidated during logout, logging falls back to an opaque
request-only ID without creating another session or aborting request processing.
