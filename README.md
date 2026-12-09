# Microservices API Gateway with Spring Cloud Gateway, Spring Security & Keycloak

A hands-on Spring Boot microservices project demonstrating how to introduce an API Gateway in front of independently running services and secure incoming requests using JWT-based authentication.

The project contains three applications:

- **API Gateway** – entry point for client requests; validates JWT access tokens and routes requests.
- **User Service** – handles user-related endpoints.
- **Order Service** – handles order-related endpoints.

Keycloak is used as the identity provider to authenticate users and issue JWT access tokens.

## Architecture

```text
                         Client
                           |
                           | HTTP request
                           | Authorization: Bearer <JWT>
                           v
                 +----------------------+
                 |      API Gateway    |
                 |   Spring Cloud      |
                 |   Gateway (WebFlux) |
                 |   Port: 8080        |
                 +----------------------+
                     |             |
             /users/**             /orders/**
                     |             |
                     v             v
           +----------------+  +----------------+
           |  User Service  |  |  Order Service |
           |  Port: 8081    |  |  Port: 8082    |
           +----------------+  +----------------+

                  Keycloak (Port: 9000)
                  - Authenticates users
                  - Issues JWT access tokens
                  - Publishes signing keys (JWKS)
```

## Technology Stack

| Technology | Purpose |
|---|---|
| Java | Application development |
| Spring Boot | Microservice application framework |
| Spring Cloud Gateway (WebFlux) | API Gateway and request routing |
| Spring Security | Request authentication and authorization |
| OAuth2 Resource Server | JWT bearer-token processing |
| Keycloak | Identity and access management |
| JWT | Carries authenticated identity and claims |
| Maven | Dependency management and build |

## Applications and Ports

| Application | Port | Responsibility |
|---|---:|---|
| API Gateway | `8080` | Entry point, JWT validation and routing |
| User Service | `8081` | User APIs |
| Order Service | `8082` | Order APIs |
| Keycloak | `9000` | Authentication and token issuance |

## 1. Run Keycloak

Start Keycloak locally using Docker:

```bash
docker run -d \
  --name keycloak \
  -p 9000:8080 \
  -e KC_BOOTSTRAP_ADMIN_USERNAME=admin \
  -e KC_BOOTSTRAP_ADMIN_PASSWORD=admin123 \
  quay.io/keycloak/keycloak:latest \
  start-dev
```

This starts Keycloak in development mode and maps the container's port `8080` to port `9000` on the host.

Open the Keycloak administration console:

```text
http://localhost:9000
```

Sign in using the bootstrap administrator credentials configured in the Docker command. These credentials are for local development only; use secure credentials and an appropriate deployment configuration outside a local environment.

## 2. Configure a Realm in Keycloak

1. Open the Keycloak administration console.
2. Create a realm named `my-realm`.
3. Select the newly created realm.

The realm issuer URL used by the Gateway is:

```text
http://localhost:9000/realms/my-realm
```

## 3. Create a Keycloak Client

Within `my-realm`:

1. Navigate to **Clients** and create a client.
2. Set the Client ID to `gateway-demo`.
3. Select **OpenID Connect** as the client type/protocol.
4. Keep **Client authentication** OFF for this local public-client password-grant demonstration.
5. Enable **Direct access grants**.
6. Save the client.

> **Development note:** Direct Access Grants use a username and password to obtain a token. This flow is used here for a simple local test. For production applications, prefer an appropriate flow such as Authorization Code with PKCE rather than embedding user credentials in a client application.

## 4. Create a Test User

1. Navigate to **Users** and create a user named `testuser`.
2. Ensure the user is enabled.
3. Set a password under **Credentials**.
4. For this local test, make sure the password is not marked as temporary.
5. If the account has required actions that prevent login, complete or remove those actions as appropriate for the test account.

A user account that is not fully set up can cause Keycloak to return an `invalid_grant` response with an `Account is not fully set up` message.

During troubleshooting, check the user's enabled status, required actions, email-verification state if applicable, and whether the password is temporary. In this setup, the realm's **Verify email** setting was already OFF; the user account's setup and credential state were also checked.

## 5. Generate a JWT Access Token

Use the Keycloak token endpoint to request an access token:

```bash
curl -X POST "http://localhost:9000/realms/my-realm/protocol/openid-connect/token" \
  -H "Content-Type: application/x-www-form-urlencoded" \
  -d "client_id=gateway-demo" \
  -d "grant_type=password" \
  -d "username=testuser" \
  -d "password=Test@12345"
```

The response contains an `access_token` along with token metadata. Use the **access token** in the `Authorization` header when calling the Gateway.

Keep test credentials out of source control. Replace the example password with the password configured for your local Keycloak user.

## 6. Configure the API Gateway

The Gateway runs on port `8080` and routes requests to the User and Order services.

Example `application.yml`:

```yaml
server:
  port: 8080

spring:
  application:
    name: gateway

  cloud:
    gateway:
      server:
        webflux:
          routes:
            - id: user-service
              uri: http://localhost:8081
              predicates:
                - Path=/users/**

            - id: order-service
              uri: http://localhost:8082
              predicates:
                - Path=/orders/**

  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: http://localhost:9000/realms/my-realm
```

The Gateway route configuration maps:

- `/users/**` to `http://localhost:8081`
- `/orders/**` to `http://localhost:8082`

The `issuer-uri` identifies the trusted Keycloak realm that issues the JWTs accepted by the Gateway.

**Important:** Keep `spring.cloud` and `spring.security` as sibling properties under the same `spring` section. Do not accidentally nest another `spring:` below `spring:`.

## 7. Add the Required Dependencies

Add the following dependencies to the Gateway's `pom.xml`:

```xml
<dependency>
    <groupId>org.springframework.cloud</groupId>
    <artifactId>spring-cloud-starter-gateway-server-webflux</artifactId>
</dependency>

<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-security</artifactId>
</dependency>

<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-oauth2-resource-server</artifactId>
</dependency>
```

Make sure the Spring Boot and Spring Cloud versions used by the project are compatible and that the Spring Cloud dependency management/BOM is configured in the Maven project.

### Why these dependencies?

- **Spring Cloud Gateway Server WebFlux:** provides the reactive API Gateway implementation and route handling.
- **Spring Boot Starter Security:** provides Spring Security's security infrastructure.
- **Spring Boot Starter OAuth2 Resource Server:** enables the Gateway to process bearer tokens and validate JWTs.

## 8. Configure Spring Security

Create a reactive security configuration in the Gateway:

```java
package com.api.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

@Configuration
public class SecurityConfig {

    @Bean
    public SecurityWebFilterChain securityWebFilterChain(
            ServerHttpSecurity http) {

        return http
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/users/**", "/orders/**").authenticated()
                        .anyExchange().permitAll()
                )
                .oauth2ResourceServer(oauth2 ->
                        oauth2.jwt(Customizer.withDefaults())
                )
                .build();
    }
}
```

### What this configuration does

- Disables CSRF protection for this stateless bearer-token API setup.
- Requires authentication for `/users/**` and `/orders/**`.
- Permits other routes unless additional rules are configured.
- Configures the Gateway as an OAuth2 Resource Server that authenticates requests using JWT bearer tokens.

This configuration checks whether a request is authenticated. It does not yet implement role-based authorization.

## 9. How JWT Validation Works

The Gateway does not need to ask Keycloak to validate every incoming API request. It can validate the JWT locally using the public signing keys published by Keycloak.

### Step 1: The client obtains a token

The client sends the user's credentials or uses an appropriate login flow with Keycloak. After successful authentication, Keycloak issues a signed JWT access token.

### Step 2: The client sends the token to the Gateway

The client includes the access token in the HTTP request:

```http
Authorization: Bearer <ACCESS_TOKEN>
```

### Step 3: Spring Security reads `issuer-uri`

The Gateway is configured with:

```yaml
spring:
  security:
    oauth2:
      resourceserver:
        jwt:
          issuer-uri: http://localhost:9000/realms/my-realm
```

This tells Spring Security which issuer/realm it should trust. It is not a route that forwards every API request to Keycloak.

### Step 4: Spring Security discovers Keycloak's metadata

Using the issuer URL, Spring Security retrieves the OpenID Connect discovery document:

```text
http://localhost:9000/realms/my-realm/.well-known/openid-configuration
```

The discovery document contains metadata about the issuer and the `jwks_uri` endpoint.

### Step 5: Spring Security obtains the public signing keys

The `jwks_uri` points to Keycloak's JSON Web Key Set (JWKS), which publishes the public keys corresponding to the keys used to sign tokens.

Keycloak signs the JWT using its private signing key. The Gateway uses the matching public key to verify the signature. The JWT's `kid` (key ID) header helps identify which key should be used.

### Step 6: Spring Security validates the token

Spring Security validates the token, including:

- The JWT signature.
- The issuer (`iss`) against the configured issuer.
- The expiration time (`exp`).
- Other relevant time claims, such as `nbf`, when present.

Additional checks, such as audience validation and role/authority mapping, may be needed depending on the application's security requirements.

### Step 7: The request is authenticated and routed

If the token is valid, Spring Security establishes an authenticated security context and the Gateway can continue processing the request.

The Gateway then applies its route configuration and forwards the request to the matching downstream service.

If the token is missing, invalid, or expired, the request is rejected with an authentication error, typically `401 Unauthorized`.

### JWT validation flow at a glance

```text
Client
  |
  | Request with Bearer JWT
  v
API Gateway
  |
  v
Spring Security Resource Server
  |
  | Reads configured issuer-uri
  v
Keycloak OIDC Discovery Endpoint
  |
  | Returns issuer metadata + jwks_uri
  v
Keycloak JWKS Endpoint
  |
  | Supplies public signing keys
  v
Spring Security
  |
  | Verifies signature and token claims
  |
  +---- Invalid / missing token ---> 401 Unauthorized
  |
  +---- Valid token ---------------> Authenticated request
                                       |
                                       v
                                  Gateway routing
                                       |
                           +-----------+-----------+
                           |                       |
                           v                       v
                      User Service            Order Service
```

## 10. Run the Applications

Start the applications locally. Make sure the downstream services are listening on the ports configured in the Gateway.

1. Start Keycloak on port `9000`.
2. Start the User Service on port `8081`.
3. Start the Order Service on port `8082`.
4. Start the API Gateway on port `8080`.

The Gateway's `localhost` route targets assume that all applications are running directly on the same host. If the Gateway runs inside a Docker container, `localhost` refers to that container; use the appropriate service/container hostname and network configuration instead.

## 11. Test the Gateway

### Test without a token

```bash
curl -v --max-time 10 http://localhost:8080/users
```

Expected result:

```http
HTTP/1.1 401 Unauthorized
WWW-Authenticate: Bearer
```

This confirms that the Gateway is reachable and that the protected route rejects an unauthenticated request.

### Test with a valid token

Replace `YOUR_ACCESS_TOKEN` with the `access_token` returned by Keycloak:

```bash
curl -v http://localhost:8080/users \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN"
```

Test the Order Service route similarly:

```bash
curl -v http://localhost:8080/orders \
  -H "Authorization: Bearer YOUR_ACCESS_TOKEN"
```

The final response depends on the downstream service's controller mappings and availability.

### Test with an invalid token

```bash
curl -v http://localhost:8080/users \
  -H "Authorization: Bearer invalid-token"
```

Expected result: `401 Unauthorized`.

## 12. Common Issues and Troubleshooting

| Symptom | What to check |
|---|---|
| `401 Unauthorized` without a token | Expected for protected routes. |
| `401 Unauthorized` with a token | Confirm that you are using the access token, that it is not expired, and that its issuer matches the configured `issuer-uri`. Check the Gateway logs for JWT validation details. |
| `invalid_grant` / `Account is not fully set up` | Check that the Keycloak user is enabled, has a valid non-temporary password, and has no incomplete required actions. |
| `ReactiveJwtDecoder` bean not found | Check that the OAuth2 Resource Server dependency is present and that `spring.security.oauth2.resourceserver.jwt.issuer-uri` is correctly nested under the single top-level `spring` property. |
| `Connection refused` to port `8081` or `8082` | Confirm that the corresponding downstream service is running and listening on the configured port. |
| `404 Not Found` | Check the Gateway path predicate and the downstream controller's request mapping. |
| `403 Forbidden` | The request may be authenticated but denied by an authorization rule. Review role/authority configuration and access rules. |
| Gateway cannot reach Keycloak | Check that Keycloak is running and that the issuer URL is reachable from the Gateway runtime. In Docker, do not assume `localhost` points to the host machine. |

## 13. Current Scope and Possible Enhancements

This project currently demonstrates:

- Three independently running Spring Boot applications.
- Centralized request entry through Spring Cloud Gateway.
- Path-based routing to User and Order services.
- JWT bearer-token authentication at the Gateway.
- Keycloak as the identity provider and JWT issuer.
- Local JWT validation by Spring Security using Keycloak's published public keys.

Possible next steps:

- Add role-based authorization using Keycloak roles and JWT claims.
- Configure and validate the expected JWT audience.
- Decide whether downstream services should independently validate tokens or trust requests from a secured internal network.
- Add rate limiting at the Gateway.
- Add service discovery instead of hard-coded localhost URLs.
- Add centralized logging, tracing, metrics, and health checks.
- Replace local development settings with production-grade secrets, TLS, and Keycloak deployment configuration.

## Notes

- This is a learning/demo setup intended for local development.
- The password-grant curl example and development Keycloak credentials are not production recommendations.
- A `401` response for a request without a token confirms that the protected route is enforcing authentication; it does not, by itself, prove that a valid-token request successfully reaches a downstream service.
