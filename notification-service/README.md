# MOMS Notification Service — API Gateway Only External Access

Java 17 / Spring Boot 4 service for template-based EMAIL, SMS, WhatsApp, and
IN_APP delivery, provider receipts, retries, preferences, and audit records.

## Production network boundary

The Notification Service keeps its internal port (`8098` by default), but that
port must not be exposed outside the host/private container network.

```text
Mobile/Web/Admin/Postman
        |
        v
API Gateway :8080 or https://api.<domain>
        |
        +-- /api/notifications/** -> notification-service:8098 (internal)
```

External clients must use the API Gateway. They must never call `:8098`
directly. The Auth Service may deliver OTP notifications through localhost,
service discovery, or a private container-network address because that is an
internal trusted service-to-service call.

`EXPOSE 8098` in the Dockerfile only documents the container port; it does not
publish it. Do not add `8098:8098` under Docker Compose `ports` in production.
Use `expose: ["8098"]` or an equivalent private Kubernetes Service instead.

## Required gateway route

```yaml
- id: notification-service
  uri: lb://notification-service
  predicates:
    - Path=/api/notifications/**
```

The gateway must preserve the request path because the service controllers are
already mapped under `/api/notifications/v1/**`.

## Auth Service OTP integration

Supported OTP types include registration, login, first login, password reset,
contact verification, and old/new contact change. Auth Service sends a
short-lived service JWT with:

- issuer: `moms-auth-service`
- audience: `notification-service`
- authorities: `notification.send`, `notification.preference.bypass`

Notification Service validates signature, issuer, audience, and expiry. Both
services must use the same `MOMS_JWT_SECRET`.

## Local run

Run internal services on their normal ports, then start the API Gateway on
`8080`. Test all external endpoints using:

```text
http://localhost:8080/api/notifications/v1/...
```

The included Postman environment has only one backend address:

```text
apiGatewayBaseUrl=http://localhost:8080
```

## Build

From the MOMS parent project:

```powershell
mvn clean test -pl services/notification-service -am
```

## Production profile

Activate:

```text
SPRING_PROFILES_ACTIVE=production
```

See `docs/API_GATEWAY_ONLY_DEPLOYMENT.md` and
`deployment/docker-compose.gateway-only.example.yml`.
