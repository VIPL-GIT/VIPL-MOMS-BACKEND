# Postman — API Gateway Only v6

1. Start Auth Service, Notification Service, Eureka, and API Gateway.
2. Ensure only the API Gateway is externally reachable.
3. Import the collection and environment.
4. Set `apiGatewayBaseUrl` to `http://localhost:8080` locally or the production
   HTTPS gateway domain.
5. Do not replace it with `http://localhost:8098` or any service-specific port.

Every request in the collection now uses:

```text
{{apiGatewayBaseUrl}}/api/notifications/v1/...
```
