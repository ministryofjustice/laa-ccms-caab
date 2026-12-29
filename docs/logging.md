# Logging

What CAAB logs about security, and what it keeps out of its logs. For the log format, levels and
local output see the [README](../README.md#logging). For where the logs are and which alerts use
them see [Monitoring and alerting](monitoring.md). For what Sentry receives see
[Error monitoring](error-monitoring.md).

## Fields on every line

Each line is one ECS JSON object. Besides the ECS fields, every request adds `request_id` and `sessionID`, and an authenticated request adds `user_id`:

| Field | Meaning |
|---|---|
| `request_id` | One request. Sentry events carry the same value |
| `sessionID` | A random ID, reused across the requests of one HTTP session. A request with no session gets its own new ID. It isn't the session cookie |
| `user_id` | Authenticated requests only. A pseudonymous identifier for the user. It is the same value for the same user, so activity can be followed without the username |
| `source.ip`, `network.forwarded_ip` | The caller's address, only when `LOG_SOURCE_ADDRESS` is on |

A security event adds `event_type` and `outcome`, and sometimes `event_detail`. A line looks like
this, and the samples below leave out the `process`, `service` and `ecs` parts:

```json
{
  "@timestamp": "2026-12-22T04:04:42.553227Z",
  "log": { "level": "INFO", "logger": "uk.gov.laa.ccms.caab.security.SecurityEventLogger" },
  "process": { "thread": { "name": "tomcat-handler-0" } },
  "service": {
    "name": "laa-ccms-caab",
    "version": "1.4.2",
    "environment": "dev",
    "node": { "name": "development-laa-ccms-caab-ui-6f9b8c7d5-k8j3h" }
  },
  "message": "Authentication succeeded",
  "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17",
  "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c",
  "user_id": "d48722fc2e5ea8d2",
  "event_type": "AUTHENTICATION_SUCCESS",
  "outcome": "SUCCESS",
  "ecs": { "version": "8.11" }
}
```

## Security events

[`SecurityEventLogger`](../src/main/java/uk/gov/laa/ccms/caab/security/SecurityEventLogger.java)
writes these. Each one is also counted in the Prometheus counter `pui_security_events_total`, with
`event_type` and `outcome` labels, which the alerts use.

| `event_type` | `outcome` | Level | Logged when | Extra fields |
|---|---|---|---|---|
| `AUTHENTICATION_SUCCESS` | `SUCCESS` | info | A user signs in | |
| `AUTHENTICATION_FAILURE` | `FAILURE` | warn | A sign-in fails, including the OIDC callback and an unknown CCMS user | `event_detail`: the OAuth2 error code or exception class |
| `LOGOUT` | `SUCCESS` | info | A user signs out | |
| `AUTHORIZATION_DENIED` | `DENIED` | warn | A rule or a controller refuses a signed-in user | `event_detail`: method and route template; `missing_functions` when a rule names them |
| `PERMISSIONS_LOADED` | `SUCCESS` | info | The user's CCMS functions are loaded at sign-in | `event_detail`: the function codes |
| `PRIVILEGES_CHANGED` | `SUCCESS` | info, or warn when one is added | The user's functions change within a session | `privileges_added`, `privileges_removed` |
| `DATA_ACCESS` | `SUCCESS`, `FAILURE` | info | A case, client, notification or document is viewed, changed, searched or downloaded | `action`, `session_case_reference`, `session_client_reference`, the ids requested, `path`. A search (`action` `SEARCH`) has `search_type`, `criteria_fields`, `result_count` and `page` instead, and `event_detail` when it fails |
| `FILE_SCAN` | `SUCCESS`, `DENIED`, `FAILURE` | info, warn, error | An uploaded file is scanned for malware | `case_reference`, `ccms_module` |
| `FILE_REJECTED` | `DENIED` | warn | An upload is refused before it is scanned | `event_detail`: the reason code |
| `INPUT_REJECTED` | `DENIED` | warn | Request input fails validation or binding | `event_detail`: exception class; `http_method`, `path` |
| `CSRF_REJECTED` | `DENIED` | warn | A request fails the CSRF check | `event_detail`: exception class; `http_method`, `path` |

`DATA_ACCESS` events are written by the `uk.gov.laa.ccms.caab.audit` logger. `action` is `VIEW`,
`CHANGE` or `SEARCH`. A search records which fields were used and how many results came back, never
the values.

## Samples

These lines were produced by running `SecurityEventLogger` and the EBS error handler through the
production ECS encoder. The identifiers are made up, and the stack trace on the error line is left out.

Sign-in succeeded, and a sign-in refused because the user has no CCMS account:

```json
{ "log": { "level": "INFO" }, "message": "Authentication succeeded", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "AUTHENTICATION_SUCCESS", "outcome": "SUCCESS" }
{ "log": { "level": "WARN" }, "message": "Authentication failed", "request_id": "c1b96d52-0e4a-47a3-8f21-5d7e9a3b6c04", "sessionID": "2b8e4f10-77a9-4c3d-a5e6-1f0d9c8b7a65", "user_id": "unknown", "event_type": "AUTHENTICATION_FAILURE", "outcome": "FAILURE", "event_detail": "ccms_user_not_found" }
```

Sign-out, and a refused request:

```json
{ "log": { "level": "INFO" }, "message": "User logged out", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "LOGOUT", "outcome": "SUCCESS" }
{ "log": { "level": "WARN" }, "message": "Access denied", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "AUTHORIZATION_DENIED", "outcome": "DENIED", "event_detail": "GET /notifications/{notification_id}" }
```

Permissions at sign-in, and a change within a session:

```json
{ "log": { "level": "INFO" }, "message": "Permissions loaded at sign-in", "user_id": "d48722fc2e5ea8d2", "event_type": "PERMISSIONS_LOADED", "outcome": "SUCCESS", "event_detail": ["CA", "NOT", "VC"] }
{ "log": { "level": "WARN" }, "message": "User privileges changed within a session", "user_id": "d48722fc2e5ea8d2", "event_type": "PRIVILEGES_CHANGED", "outcome": "SUCCESS", "privileges_added": ["VC"], "privileges_removed": ["CA"] }
```

A notification viewed, and a client search:

```json
{ "log": { "level": "INFO", "logger": "uk.gov.laa.ccms.caab.audit" }, "message": "Case or client data accessed", "user_id": "d48722fc2e5ea8d2", "event_type": "DATA_ACCESS", "action": "VIEW", "outcome": "SUCCESS", "session_case_reference": "300000001", "session_client_reference": "CL1234567", "notification_id": "9876543", "path": "/notifications/{notification_id}" }
{ "log": { "level": "INFO", "logger": "uk.gov.laa.ccms.caab.audit" }, "message": "Records searched", "user_id": "d48722fc2e5ea8d2", "event_type": "DATA_ACCESS", "action": "SEARCH", "outcome": "SUCCESS", "search_type": "CLIENT", "criteria_fields": "forename,surname,dateOfBirth", "result_count": 3, "page": 0 }
```

A change that failed, an upload the antivirus scan rejected, input refused, and a request refused for its CSRF token:

```json
{ "log": { "level": "INFO", "logger": "uk.gov.laa.ccms.caab.audit" }, "message": "Case or client data accessed", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "DATA_ACCESS", "action": "CHANGE", "outcome": "FAILURE", "session_case_reference": "300000001", "session_client_reference": "CL1234567", "proceeding_id": "12345", "path": "/case/{case_id}/proceedings/{proceeding_id}" }
{ "log": { "level": "WARN" }, "message": "Uploaded file scanned", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "FILE_SCAN", "outcome": "DENIED", "case_reference": "300000001", "ccms_module": "APPLICATION" }
{ "log": { "level": "WARN" }, "message": "Request input rejected", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "INPUT_REJECTED", "outcome": "DENIED", "event_detail": "MissingServletRequestParameterException", "http_method": "POST", "path": "/case/{case_id}/proceedings" }
{ "log": { "level": "WARN" }, "message": "Request refused: CSRF token rejected", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2", "event_type": "CSRF_REJECTED", "outcome": "DENIED", "event_detail": "InvalidCsrfTokenException", "http_method": "POST", "path": "/case/{case_id}/proceedings" }
```

An upload refused, and an error from a failed call to EBS:

```json
{ "log": { "level": "WARN" }, "message": "Uploaded file rejected", "user_id": "d48722fc2e5ea8d2", "event_type": "FILE_REJECTED", "outcome": "DENIED", "event_detail": "EXTENSION_NOT_ALLOWED" }
{ "log": { "level": "ERROR", "logger": "uk.gov.laa.ccms.caab.client.AbstractApiClientErrorHandler" }, "message": "Failed to retrieve Clients with parameters: first-name, surname - the API responded: status=500", "request_id": "7f3c1a9e-5b2d-4e68-9c41-0a8d2f6b3e17", "sessionID": "9f5de6e6-b841-4398-932d-d95fb651748c", "user_id": "d48722fc2e5ea8d2" }
```

## What is kept out of the logs

Logs carry identifiers, not personal data. The rules:

- **Users** are logged as `user_id`, never as a name, email or username. A log call that has to name
  a user passes the login id through `UserIdentifier.pseudonymise`.
- **Search values** (names, dates of birth, National Insurance numbers, counsel names) aren't logged.
  A search logs the fields used and the result count. An API failure logs the names of the query
  parameters, never their values.
- **API error bodies** are logged through `LogMasker.errorSummary`, which keeps only the status and
  the code and field name of each error, and reports anything else as omitted.
- **URLs** are logged without their query string. Security and data-access events record the route
  template (`/notifications/{notification_id}`), so ids in the path aren't repeated. The request line
  logged for each controller request is the path as requested, so it can carry an id.
- **Exception messages** aren't printed. A stack trace keeps its exception classes and locations. The
  JSON output drops the message of an exception (`ErrorMessageRedactingJsonMembersCustomizer`), and
  `MessagelessStackTracePrinter` does the same for the stack trace.
- **CSP reports** log the directives, the policy, and the document, blocked and source URLs without
  their query strings. A report that can't be read logs only its length.

Spring MVC and the HTTP client print request and response data when their debug logging is on, so
`application.yml` pins `org.springframework.web.servlet.view`, `org.springframework.core.codec`,
`org.springframework.web.HttpLogging`, `org.springframework.web.reactive.function.client` and
`reactor.netty` to `info`. Raising `ROOT_LOGGING_LEVEL`, `SPRING_LOGGING_LEVEL` or
`APP_LOGGING_LEVEL` to `debug` doesn't change them.

### Tests

- `PersonalDataInLogsTest` sends personal data through the client search, the counsel search and the
  CSP report endpoint with debug on, and checks none of it reaches the log output. It fails if one of
  the pins above is removed.
- `SecurityEventLoggerTest` and `LoggingInterceptorTest` check each event's fields.
- `ApiClientErrorMessagePrivacyTest` and `StructuredExceptionLoggingTest` check API errors and
  exceptions.

## Adding a log call

- Log identifiers (case reference, client reference, ids), counts, statuses and class names.
- Don't pass a DTO, a request parameter, a form value or an API response to a log call. If you need
  to know that a value was invalid, say so without the value.
- For a new security event, add an `EventType` and a `SecurityEventLogger` method, and add the
  event to the counter's series so it appears at zero.
