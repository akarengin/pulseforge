# PulseForge

![Java](https://img.shields.io/badge/Java-21-ED8B00?logo=openjdk&logoColor=white)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.10-6DB33F?logo=springboot&logoColor=white)
![PostgreSQL](https://img.shields.io/badge/PostgreSQL-16-4169E1?logo=postgresql&logoColor=white)
![Docker](https://img.shields.io/badge/Docker-Compose-2496ED?logo=docker&logoColor=white)
![RabbitMQ](https://img.shields.io/badge/RabbitMQ-3.13-FF6600?logo=rabbitmq&logoColor=white)

**PulseForge** is a multi-tenant event ingestion and analytics platform. It provides workspace and project management, JWT/API-key authentication, asynchronous event processing, and tenant-isolated event storage.

## Overview

PulseForge lets applications submit events under a workspace and project, then process and store those events asynchronously. Authorization is enforced with Spring Security and project/workspace roles, while API keys enable project-level event ingestion.

See [architecture.md](./architecture.md) for the target architecture and planned production evolution.

## Key Features

- REST API for users, workspaces, projects, memberships, API keys, and events
- JWT authentication for management operations
- Project API-key authentication for event ingestion
- Workspace and project role-based authorization
- Asynchronous event publishing through RabbitMQ
- Redis-backed idempotency checks
- PostgreSQL persistence with Flyway migrations
- Manual RabbitMQ acknowledgments and dead-letter queue
- Health, metrics, and Prometheus endpoints
- Architecture and integration tests, including Testcontainers

## Architecture

```mermaid
flowchart LR
    Client[Client Application]
    User[User / API Key]

    subgraph Application["Spring Boot Application"]
        API[REST API]
        Auth[JWT / API Key Security]
        Publisher[Event Publisher]
        Consumer[Event Consumer]
    end

    Redis[(Redis)]
    Rabbit[(RabbitMQ)]
    PostgreSQL[(PostgreSQL)]

    User --> Auth
    Client --> Auth
    Auth --> API
    API -->|JWT operations| PostgreSQL
    API -->|Publish event| Publisher
    Publisher -->|Idempotency| Redis
    Publisher --> Rabbit
    Rabbit --> Consumer
    Consumer -->|Persist event| PostgreSQL
    Consumer -->|ACK / DLQ| Rabbit
```

Event ingestion is asynchronous: the API validates authorization and reserves an idempotency key, publishes the event to RabbitMQ, and returns `202 Accepted`. A RabbitMQ consumer persists the event to PostgreSQL and acknowledges the message after success. Duplicate database deliveries are acknowledged, while unexpected processing failures are rejected to the dead-letter queue.

## Technology Stack

- **Language:** Java 21
- **Framework:** Spring Boot 3.5.10
- **Security:** Spring Security and JJWT
- **Persistence:** PostgreSQL 16, Spring Data JPA, Hibernate, and Flyway
- **Messaging:** RabbitMQ 3.13
- **Caching:** Redis 7
- **Infrastructure:** Docker Compose
- **Testing:** JUnit 5, Spring Boot Test, Testcontainers, Awaitility, and ArchUnit
- **Object Mapping:** Lombok and MapStruct

## Getting Started

### Prerequisites

- Java 21
- Docker and Docker Compose

### 1. Start infrastructure

```bash
docker-compose up -d
```

This starts PostgreSQL, Redis, and RabbitMQ. The RabbitMQ management UI is available at `http://localhost:15672` with the development credentials configured in `docker-compose.yml`.

### 2. Configure JWT

Set the required JWT secret and optionally override the token expiration:

```bash
set JWT_SECRET=replace-with-a-long-random-secret
set JWT_EXPIRATION=900000
```

On macOS or Linux:

```bash
export JWT_SECRET='replace-with-a-long-random-secret'
export JWT_EXPIRATION=900000
```

### 3. Run the application

Windows:

```bash
mvnw.cmd spring-boot:run
```

macOS or Linux:

```bash
./mvnw spring-boot:run
```

The application listens on `http://localhost:8080` by default.

### 4. Verify the application

```bash
curl http://localhost:8080/actuator/health
```

## API Documentation

The main endpoint groups are:

| Area | Base path | Authentication |
|------|-----------|----------------|
| Users | `/api/users` | Public for registration |
| Login | `/auth/login` | Public |
| Workspaces | `/api/workspaces/**` | JWT bearer token |
| Projects | `/api/workspaces/{workspaceId}/projects/**` | JWT bearer token |
| Workspace memberships | `/api/workspaces/{workspaceId}/members/**` | JWT bearer token |
| Project memberships | `/api/workspaces/{workspaceId}/projects/{projectId}/members/**` | JWT bearer token |
| Project API keys | `/api/workspaces/{workspaceId}/projects/{projectId}/api-keys/**` | JWT bearer token |
| Events | `/api/workspaces/{workspaceId}/projects/{projectId}/events/**` | JWT or project `X-API-Key` |
| Health and metrics | `/actuator/**` | Public |

JWT-protected endpoints use:

```http
Authorization: Bearer <token>
```

API-key event ingestion uses:

```http
X-API-Key: <api-key>
```

Example event request:

```bash
curl -X POST \
  "http://localhost:8080/api/workspaces/<workspace-id>/projects/<project-id>/events" \
  -H "X-API-Key: <api-key>" \
  -H "Content-Type: application/json" \
  -d '{
    "type": "checkout.completed",
    "payload": "{\"amount\":2999,\"currency\":\"USD\"}",
    "idempotencyKey": "checkout-123"
  }'
```

## Testing

Run the complete test suite:

```bash
./mvnw test
```

The suite covers authentication, project authorization, event integration, and architecture boundaries. Testcontainers is used where PostgreSQL or RabbitMQ infrastructure is required.

## Project Structure

```text
src/
├── main/
│   ├── java/com/akarengin/pulseforge/
│   │   ├── common/          # Security, JWT, shared entities and exceptions
│   │   ├── ingestion/       # Event API, publishing, queries and persistence
│   │   ├── processing/      # RabbitMQ event consumer
│   │   ├── project/         # Projects, memberships and API keys
│   │   ├── user/            # Users and login
│   │   └── workspace/       # Workspaces and memberships
│   └── resources/
│       ├── db/migration/    # Flyway database migrations
│       └── application.yml  # Application configuration
└── test/
    └── java/com/akarengin/pulseforge/

architecture.md
current-architecture.md
docker-compose.yml
pom.xml
```

## Design Decisions

### RabbitMQ for Event Processing

RabbitMQ decouples event ingestion from database persistence and absorbs short traffic bursts. Messages use manual acknowledgments, so successful processing is acknowledged explicitly and failures can be routed to a dead-letter queue.

### Redis for Idempotency

Redis provides a fast first-line check for duplicate event keys. The database also retains idempotency constraints as a final correctness boundary.

### PostgreSQL and Flyway

PostgreSQL stores workspace, project, membership, API-key, and event data. Flyway keeps schema changes versioned and JPA is configured with `ddl-auto: validate` to prevent startup-time schema mutation.

### Stateless Authentication

The application uses stateless JWT authentication for management operations and project API keys for event ingestion. API requests cannot mix `Authorization` and `X-API-Key` authentication headers.

## License

No license file or license metadata is currently included in this repository.
