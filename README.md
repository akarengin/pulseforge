# PulseForge

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.10-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13-FF6600?logo=rabbitmq&logoColor=white)

PulseForge is a multi-tenant event ingestion and querying backend. Applications submit events to a workspace and project, and the backend processes them asynchronously for later retrieval.

## Features

- User registration and login
- Workspace and project management with separate membership roles
- Project API keys for event ingestion
- RabbitMQ publishing and consumption with manual acknowledgments and a dead-letter queue
- Redis idempotency checks backed by a PostgreSQL uniqueness constraint
- Event retrieval by workspace, project, and event type
- Spring Boot Actuator health and metrics endpoints
- OpenAPI documentation with Swagger UI
- Flyway migrations and Testcontainers integration tests

## Architecture

```mermaid
flowchart LR
    Client[Client application] --> API[Spring Boot REST API]
    API -->|Management and event queries| DB[(PostgreSQL)]
    API --> Publisher[Event publisher]
    Publisher -->|Idempotency check| Redis[(Redis)]
    Publisher --> Queue[(RabbitMQ)]
    Queue --> Consumer[Event consumer]
    Consumer -->|Persist event| DB
    Consumer -->|ACK or NACK| Queue
```

The API and RabbitMQ consumer run in the same Spring Boot application. Ingestion returns `202 Accepted` after publishing. The consumer writes the event to PostgreSQL and acknowledges the message after persistence. Duplicate deliveries are acknowledged, and other processing failures are rejected for dead-lettering.

Redis checks idempotency keys before publishing. If Redis is unavailable, publishing continues and the database uniqueness constraint remains the final duplicate check.

See [architecture.md](./architecture.md) for the target architecture and future plans.

## Technology stack

| Area | Technology |
| --- | --- |
| Runtime | Java 21, Spring Boot 3.5.10 |
| Web and persistence | Spring MVC, Spring Data JPA, Hibernate |
| API documentation | springdoc-openapi, Swagger UI |
| Data | PostgreSQL 16, Flyway |
| Messaging | RabbitMQ 3.13 |
| Idempotency | Redis 7, PostgreSQL |
| Identity and roles | Spring Security, JWT, project API keys |
| Testing | JUnit 5, Spring Boot Test, Testcontainers, ArchUnit |
| Local infrastructure | Docker Compose |

## Getting started

### Prerequisites

- Java 21
- Docker with Docker Compose

### 1. Start infrastructure

```bash
docker compose up -d
```

Compose starts PostgreSQL, Redis, and RabbitMQ. The RabbitMQ management UI is available at `http://localhost:15672`.

### 2. Configure and run the application

Review [application.yml](./src/main/resources/application.yml) for the application settings and supply the required environment values before starting.

On Windows PowerShell

```powershell
.\mvnw.cmd spring-boot:run
```

On macOS or Linux

```bash
./mvnw spring-boot:run
```

### 3. Check health

```bash
curl http://localhost:8080/actuator/health
```

The application defaults to `http://localhost:8080`. Flyway applies database migrations at startup.

To stop the local infrastructure

```bash
docker compose down
```

## API overview

After starting the application, open [Swagger UI](http://localhost:8080/swagger-ui.html) to explore the API. The [OpenAPI JSON specification](http://localhost:8080/v3/api-docs) is also available for API tooling.

Management operations use JWTs. Event ingestion also supports project API keys.

| Method | Path | Purpose |
| --- | --- | --- |
| POST | `/api/users` | Register a user |
| POST | `/auth/login` | Log in |
| POST | `/api/workspaces` | Create a workspace |
| GET | `/api/workspaces/{workspaceId}` | Retrieve a workspace |
| GET, POST | `/api/workspaces/{workspaceId}/members` | List or add workspace members |
| PUT, DELETE | `/api/workspaces/{workspaceId}/members/{userId}` | Update or remove a workspace member |
| GET, POST | `/api/workspaces/{workspaceId}/projects` | List or create projects |
| GET, DELETE | `/api/workspaces/{workspaceId}/projects/{projectId}` | Retrieve or delete a project |
| GET, POST | `/api/workspaces/{workspaceId}/projects/{projectId}/members` | List or add project members |
| PUT, DELETE | `/api/workspaces/{workspaceId}/projects/{projectId}/members/{userId}` | Update or remove a project member |
| POST | `/api/workspaces/{workspaceId}/projects/{projectId}/api-keys` | Create a project API key |
| DELETE | `/api/workspaces/{workspaceId}/projects/{projectId}/api-keys/{keyId}` | Delete a project API key |
| GET, POST | `/api/workspaces/{workspaceId}/projects/{projectId}/events` | Query or ingest events |

Event queries also accept the `type` query parameter. A user must belong to the workspace before being added to one of its projects.

### Event request body

Send a JSON object to the events endpoint. The `payload` field is an object, and `idempotencyKey` identifies the event within the workspace.

```json
{
  "type": "checkout.completed",
  "payload": {
    "amount": 2999,
    "currency": "USD"
  },
  "idempotencyKey": "checkout-123"
}
```

Event persistence is asynchronous, so a newly accepted event may not appear in query results immediately.

## Testing

Run the test suite with Docker available for Testcontainers

```bash
./mvnw test
```

On Windows PowerShell

```powershell
.\mvnw.cmd test
```

The suite includes controller and service tests, architecture checks, and integration tests using PostgreSQL, Redis, and RabbitMQ containers.

## Project layout

```text
src/main/java/com/akarengin/pulseforge/
├── common/       # Shared entities, exceptions and application components
├── ingestion/    # Event API, publishing, queries and persistence
├── processing/   # RabbitMQ consumer
├── project/      # Projects, memberships and API keys
├── user/         # User registration and login
└── workspace/    # Workspaces and memberships

src/main/resources/
├── application.yml
└── db/migration/ # Flyway migrations

src/test/         # Unit and integration tests
```

## Current scope

The backend provides event retrieval. Aggregated analytics endpoints, dashboards, and a separate worker deployment are not implemented. Prometheus export is configured, but the Prometheus registry dependency is not declared in the build. Correlation IDs are not currently implemented.
