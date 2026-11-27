# API Gateway Only Deployment

## Public ports

Only the API Gateway is mapped to a public host port. Database, Eureka, Auth,
Notification, and other service ports remain on localhost or the private
container network.

## Internal communication

- API Gateway -> Notification Service: `lb://notification-service` or private
  network address `notification-service:8098`.
- Auth Service -> Notification Service: trusted service JWT over localhost,
  service discovery, or private network.
- External clients -> API Gateway only.

## Required controls

1. Do not publish `8098` in Docker Compose `ports`.
2. Do not create a public load-balancer listener for Notification Service.
3. Do not add direct Nginx routes to `8098`; proxy only to the API Gateway.
4. Permit provider status webhooks through the gateway path and retain webhook
   token validation.
5. Restrict actuator endpoints to internal monitoring or gateway policy.
6. Use HTTPS on the public gateway in production.

## Spring Cloud Gateway route

```yaml
spring:
  cloud:
    gateway:
      routes:
        - id: notification-service
          uri: lb://notification-service
          predicates:
            - Path=/api/notifications/**
```
