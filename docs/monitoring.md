# Monitoring and alerting

How CAAB is monitored, who is alerted, and how to check its health and find its logs. The full
list of alert rules, and what to do for each, is on the
[Alerting rules](https://dsdmoj.atlassian.net/wiki/spaces/CCMS/pages/5656084560/Alerting+rules)
Confluence page.

What CAAB logs about security, with samples, and what it keeps out of its logs, is in
[Logging](logging.md).

## Alerts

The PUI Modernisation team owns every alert. Production alerts go to `#laa-pui-mod-alerts-prod`,
everything else to `#laa-pui-mod-alerts-non-prod`.

| Source | What fires | Defined in |
|---|---|---|
| Prometheus service rules, for every service | For example 5xx responses, crash looping, out-of-memory, pod not ready, slow endpoints and secret changes | `laa-ccms-caab-service/templates/prometheus-rules.yaml` in [laa-ccms-caab-helm-charts](https://github.com/ministryofjustice/laa-ccms-caab-helm-charts) |
| Prometheus security rules, for the UI and each API | For example bursts of failed sign-ins, access denials or rejected input on every service, and malware found or privileges changed on the UI | UI: `laa-ccms-caab-service/charts/laa-ccms-caab-ui/templates/prometheus-security-rules-laa-ccms-caab-ui.yml`; APIs: `laa-ccms-caab-service/templates/_api-security-rules.tpl`; both in the same repo |
| Sentry | A new or regressed error in the UI | See [error monitoring](error-monitoring.md) |

Each Prometheus alert carries `tier` (`danger` or `warning`), `owner`, `environment` and `service`
labels, and links to the service's dashboard and to its logs in OpenSearch. Most security rules
count the events `SecurityEventLogger` records in `pui_security_events_total`. The rule files are
the source of truth for what fires and when.

## Checking health

| Environment | Namespace | Release |
|---|---|---|
| development | `laa-ccms-civil` | `development` |
| test | `laa-ccms-civil-test` | `test` |
| preprod | `laa-ccms-civil-preprod` | `preprod` |
| prod | `laa-ccms-civil-prod` | `production` |

Each service reports its health on the management port, 8081, which the ingress doesn't expose.
Kubernetes polls `/actuator/health/liveness` and `/actuator/health/readiness` there. To check it
yourself:

```shell
kubectl -n laa-ccms-civil port-forward deploy/development-laa-ccms-caab-ui 8081:8081
curl localhost:8081/actuator/health
```

A healthy service returns `{"groups":["liveness","readiness"],"status":"UP"}`. Component details
are hidden, so use the logs to see what failed.

## Finding the logs

The services log JSON to stdout, which Cloud Platform ships to
[OpenSearch](https://app-logs.cloud-platform.service.justice.gov.uk/_dashboards). Filter on
`kubernetes.namespace_name` and `kubernetes.container_name` (`<release>-<service>`, e.g.
`development-laa-ccms-caab-ui`), or follow an alert's **Application logs** link. Logs are
searchable for 30 days and deleted after 366.

Fields the UI adds to each line:

| Field | Use |
|---|---|
| `request_id` | One request; Sentry events carry the same value |
| `sessionID` | A random ID kept for the life of the HTTP session, so it groups a signed-in user's requests. A request without a session gets a new one. It isn't the session cookie |
| `user_id` | A hashed user identifier |
| `source.ip`, `network.forwarded_ip` | The caller's address, when `LOG_SOURCE_ADDRESS` is on |
| `event_type`, `outcome` | Security events, e.g. `AUTHORIZATION_DENIED` / `DENIED` |
