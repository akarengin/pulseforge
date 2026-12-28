# Target Architecture

> This document describes the intended architecture. It may include components that are not yet implemented.

## Problem Statement

Build a multi-tenant event ingestion platform with asynchronous processing and event queries.

### Proposed service objectives

These are planning targets. They have not been validated by load tests.

- **Ingestion throughput** — 1,000 events/sec sustained and 2,000 events/sec during bursts
- **Latency** — p99 under 100 ms for ingestion responses and under 50 ms for planned analytics queries
- **Availability** — 99.9% uptime target
- **Isolation** — Workspace and project scoping
- **Idempotency** — Duplicate detection using workspace-scoped keys

The workload and latency targets require validation under a representative payload mix and deployment.

**Constraints**

- Keep operations manageable for a small team.
- Use Docker Compose for local development before considering Kubernetes.

## System Overview

The diagram shows a proposed multi-instance deployment. In the current application, the API, publisher, and consumer run in the same Spring Boot process. Separate worker deployments, a load balancer, and the metrics stack are future deployment options.

```mermaid
graph TB
    Client[Client applications] --> LB[Proposed load balancer]
    LB --> API1[API instance 1]
    LB --> API2[API instance N]
    API1 -->|Reserve idempotency key| Redis[(Redis)]
    API2 -->|Reserve idempotency key| Redis
    API1 -->|Publish event| RMQ[(RabbitMQ event queue)]
    API2 -->|Publish event| RMQ
    API1 -->|Query| PG[(PostgreSQL)]
    API2 -->|Query| PG
    RMQ -->|Deliver| W1[Proposed worker 1]
    RMQ -->|Deliver| W2[Proposed worker N]
    W1 -->|Persist| PG
    W2 -->|Persist| PG
    Prom[Proposed Prometheus] -->|Scrape metrics| API1
    Prom -->|Scrape metrics| API2
    Graf[Proposed Grafana] -->|Query metrics| Prom
```

---

## Design Decisions

### RabbitMQ for asynchronous processing

RabbitMQ decouples the HTTP response from event persistence and allows messages to wait while consumers catch up. Manual acknowledgment supports redelivery of unacknowledged messages after a consumer disconnects. It does not guarantee end-to-end delivery on its own.

Throughput and queue capacity depend on the deployment and workload. Benchmark before choosing capacity limits or comparing RabbitMQ with other brokers.

### Redis and PostgreSQL for duplicate detection

The publisher reserves a workspace-scoped idempotency key in Redis with a one-hour TTL. PostgreSQL enforces uniqueness on the pair `(workspace_id, idempotency_key)` when the event is persisted.

If Redis is unavailable, the publisher proceeds without a reservation. The database remains the final uniqueness boundary. A reservation alone does not establish that the event was persisted.

### Hourly aggregations (planned)

A proposed scheduled job would summarize events by workspace, project, event type, and hour. Queries could read those rollups once they exist.

The number of rows depends on the number of groups and hours. Freshness depends on the schedule and job duration. Measure storage and query latency before adopting this approach.

### Asynchronous ingestion

The API returns `202 Accepted` after the publisher returns. Persistence occurs separately, so the response does not confirm that a row exists. Processing delay depends on queue depth and consumer capacity.

---

## Request Flows

### Event Ingestion

```mermaid
sequenceDiagram
    participant C as Client
    participant A as API and publisher
    participant R as Redis
    participant Q as RabbitMQ
    participant W as Consumer
    participant D as PostgreSQL
    C->>A: Submit event
    A->>R: Reserve workspace idempotency key
    alt Key already reserved
        A->>C: 202 Accepted, skipped
    else Key reserved or Redis unavailable
        A->>Q: Send event
        alt Send returns normally
            A->>C: 202 Accepted
            opt Broker delivers message
                Q->>W: Deliver message
                W->>D: Persist event
                alt Persistence succeeds or idempotency duplicate
                    W->>Q: ACK
                else Processing fails
                    W->>Q: NACK without requeue
                end
            end
        else Send throws
            opt Reservation was created
                A->>R: Best-effort reservation deletion
            end
            A->>C: Error response
        end
    end
```

Three stages matter. **Reserved** means Redis recorded the key. **Published** means the send call returned normally, without implying a broker confirmation. **Persisted** means the database transaction committed.

Redis failures currently allow publishing to continue. A failed send triggers best-effort deletion of any reservation created by the publisher. If persistence fails after the send, an existing reservation remains. A client retry with the same key may receive `202` without republishing until the reservation expires. Recovery of dead-lettered messages is a separate operational concern.

### Analytics Query (planned)

The following query cache and aggregation endpoint are proposed and are not part of the current API.

```mermaid
sequenceDiagram
    participant C as Client
    participant A as API
    participant R as Redis
    participant D as PostgreSQL
    C->>A: GET /analytics
    A->>R: Check query cache
    alt Cache hit
        R->>A: Cached result
        A->>C: 200 OK
    else Cache miss
        A->>D: Query hourly aggregations
        D->>A: Result set
        A->>R: Cache result
        A->>C: 200 OK
    end
```

## Multi-Tenancy Isolation

```mermaid
graph LR
    subgraph "Workspace A"
        UA[User A]
        PA[Project A1]
        EA[Events A]
    end
    
    subgraph "Workspace B"
        UB[User B]
        PB[Project B1]
        EB[Events B]
    end
    
    UA -->|workspace_id=1| PA
    PA -->|workspace_id=1| EA
    
    UB -->|workspace_id=2| PB
    PB -->|workspace_id=2| EB
    
    style EA fill:#e1f5e1
    style EB fill:#e1e5f5
```

**Enforcement:**
- Event and project queries are scoped by workspace and project IDs
- JWT contains the authenticated user context; API keys are mapped to projects
- Database indexes include `workspace_id` as first column

---

## Data Model

The current entities use UUID identifiers. The aggregation table below is planned.

```mermaid
erDiagram
    WORKSPACE ||--o{ PROJECT : contains
    WORKSPACE ||--o{ WORKSPACE_MEMBERSHIP : has
    USER ||--o{ WORKSPACE_MEMBERSHIP : joins
    PROJECT ||--o{ PROJECT_MEMBERSHIP : has
    USER ||--o{ PROJECT_MEMBERSHIP : joins
    PROJECT ||--o{ API_KEY : has
    WORKSPACE ||--o{ EVENT : scopes
    PROJECT ||--o{ EVENT : receives
    WORKSPACE ||--o{ EVENT_AGGREGATION : groups
    PROJECT ||--o{ EVENT_AGGREGATION : groups

    WORKSPACE {
        uuid id PK
        string name UK
        timestamp created_at
        timestamp updated_at
    }
    USER {
        uuid id PK
        string email UK
        string password_hash
        timestamp created_at
        timestamp updated_at
    }
    WORKSPACE_MEMBERSHIP {
        uuid id PK
        uuid workspace_id FK
        uuid user_id FK
        string role
        timestamp created_at
    }
    PROJECT {
        uuid id PK
        uuid workspace_id FK
        string name
        timestamp created_at
        timestamp updated_at
    }
    PROJECT_MEMBERSHIP {
        uuid id PK
        uuid project_id FK
        uuid user_id FK
        string role
        timestamp created_at
    }
    API_KEY {
        uuid id PK
        uuid project_id FK
        string key_hash UK
        timestamp created_at
    }
    EVENT {
        uuid id PK
        uuid workspace_id FK
        uuid project_id FK
        string idempotency_key
        string type
        jsonb payload
        timestamp timestamp
    }
    EVENT_AGGREGATION {
        uuid id PK
        uuid workspace_id FK
        uuid project_id FK
        timestamp hour_bucket
        string event_type
        bigint count
    }
```

Event idempotency is unique on `(workspace_id, idempotency_key)`. Workspace and project memberships are unique per user and respective workspace or project.

`EVENT_AGGREGATION` is a proposed rollup grouped by workspace, project, event type, and hour. It summarizes multiple events and is not a direct child of an individual event.

## Failure Analysis

### Current behavior

- **RabbitMQ send fails** — The publisher attempts to delete its Redis reservation and rethrows. A typical unhandled AMQP exception reaches the generic HTTP 500 handler.
- **Redis unavailable** — The publisher proceeds without a reservation. The database uniqueness constraint still applies.
- **PostgreSQL or processing failure** — The consumer negatively acknowledges the message without requeueing. The configured dead-letter route sends it to the DLQ. The reservation can remain until expiry.
- **Duplicate persistence** — The consumer acknowledges an identified idempotency constraint violation. Other integrity violations are rejected without requeueing.
- **Consumer disconnects** — RabbitMQ can redeliver unacknowledged messages. A crash after database commit and before acknowledgment can cause a duplicate delivery.

Manual acknowledgment helps control redelivery. End-to-end delivery also depends on publish confirmation, broker durability, and recovery of failed messages. The current publisher does not establish a broker-confirmed delivery guarantee.

### Proposed failure handling

The following behaviors are future targets and require implementation and validation.

- Return `503` for unavailable publishing and apply client backoff.
- Bound queue capacity and return `503` on overload before accepting more work.
- Define retry and dead-letter policies for transient persistence failures.
- Use readiness checks and a load balancer to stop routing traffic to unavailable instances.

---

## Trade-Offs

| Decision | Benefit | Cost | When to revisit |
|----------|---------|------|-----------------|
| Async ingestion | Decouples request handling from persistence | Eventual consistency and recovery work | When synchronous confirmation is required |
| Planned rollups | Potentially cheaper aggregate queries | Additional storage and delayed freshness | When finer-grained results are needed |
| Manual ACK | Explicit message disposition and redelivery control | Duplicate handling and recovery complexity | When delivery requirements change |
| Single PostgreSQL primary | Straightforward transactions | Write capacity must be measured | When write load exceeds tested capacity |
| Redis idempotency | Avoids repeated publishes for reserved keys | Reservation can outlive failed processing | When recovery requirements change |
| Docker Compose | Simple local setup | Single-host failure domain | When multi-host deployment is needed |
| RabbitMQ | Fits queue-based asynchronous processing | Broker operations and recovery | When workload or replay requirements change |

## Deployment

### Local Development: Docker Compose

**Local Development:**
```bash
docker-compose up -d  # PostgreSQL + Redis + RabbitMQ
./mvnw spring-boot:run
curl http://localhost:8080/actuator/health
```

**Why Docker Compose?**
- Provides a repeatable local environment. Capacity has not been validated.
- Entire stack runs on single machine
- Fast iteration (no K8s complexity)
- Production-like environment locally

**Limitations:**
- Single point of failure (no HA)
- Vertical scaling only
- Manual deployment process

---

### Production Target: Kubernetes

**Production Architecture:**

```mermaid
graph TB
    subgraph "Production Environment"
        subgraph "Compute"
            K8S[Kubernetes Cluster]
            POD1[API Pod 1]
            POD2[API Pod N]
            WPOD1[Worker Pod 1]
            WPOD2[Worker Pod N]
        end
        
        subgraph "Managed Services"
            RDS[(RDS PostgreSQL<br/>Multi-AZ)]
            ELASTICACHE[(ElastiCache Redis<br/>Cluster Mode)]
            MQ[Amazon MQ<br/>RabbitMQ]
        end
        
        subgraph "Observability"
            CW[CloudWatch Logs]
            PROM[Prometheus]
            GRAF[Grafana]
        end
        
        K8S --> POD1
        K8S --> POD2
        K8S --> WPOD1
        K8S --> WPOD2
        
        POD1 --> RDS
        POD2 --> RDS
        POD1 --> ELASTICACHE
        POD2 --> ELASTICACHE
        POD1 --> MQ
        POD2 --> MQ
        
        WPOD1 --> RDS
        WPOD2 --> RDS
        WPOD1 --> MQ
        WPOD2 --> MQ
        
        POD1 --> CW
        POD2 --> CW
        PROM -->|Scrape metrics| POD1
        PROM -->|Scrape metrics| POD2
        GRAF -->|Query metrics| PROM
    end
```

**Why Not K8s Yet?**
- Local development does not require a Kubernetes cluster.
- Premature optimization adds operational burden
- Small team (1-2 engineers) → simplicity matters
- K8s justified when horizontal scaling required

**Migration Path:**
1. Containerize app (Dockerfile with multi-stage build)
2. Deploy to single EC2 instance (Docker Compose)
3. Add load balancer when traffic grows
4. Migrate to ECS/EKS when multi-host needed

---

## Scaling Strategy

### Proposed scaling approach

No instance counts, throughput limits, or latency improvements have been validated. Use load tests and observed saturation to select thresholds.

| Component | Potential scaling method | Signals to evaluate |
| --- | --- | --- |
| API | Add application instances | Request latency, CPU, and request rate |
| Consumers | Add consumer capacity | Queue depth, oldest-message age, and persistence latency |
| PostgreSQL | Tune writes, then evaluate replicas for reads | Commit latency, connection use, and read load |
| Redis | Evaluate replication or clustering | Memory use, latency, and availability |
| RabbitMQ | Evaluate broker capacity and queue layout | Publish latency, backlog, and resource use |

### At 10x the proposed sustained workload

The planning scenario is 10,000 events/sec, ten times the proposed 1,000 events/sec baseline. The actual bottleneck is unknown until measured.

Potential options include batching writes, distributing queue traffic, and separating read workloads. Evaluate PostgreSQL table partitioning within one database separately from database sharding, which distributes data across databases and requires routing.

For Redis, Sentinel can manage failover for non-clustered replication. Redis Cluster has its own failover mechanism and distributes keys across shards. Choose the deployment model after measuring capacity and availability needs.

## Future Enhancements

### If Real-Time Analytics Required
**Target gap:** Planned hourly aggregations would introduce a delay dependent on the schedule and job duration.

**Solution:**
1. **Kafka + ksqlDB** for streaming aggregations
2. **Materialized views** in PostgreSQL (incremental refresh)
3. **WebSocket API** to push updates to clients
4. **Time-series DB** (TimescaleDB) for high-cardinality metrics

**Trade-off:** Additional components and operational complexity. Evaluate against freshness requirements.

---

### If Multi-Region Required
**Target gap:** Single-region deployment (high latency for distant users)

**Solution:**
1. **PostgreSQL cross-region replication** (async, read replicas per region)
2. **RabbitMQ federation** (queue mirroring across regions)
3. **Redis geo-replication** (active-active with conflict resolution)
4. **Global load balancer** (route to nearest region)

**Trade-off:** Eventual consistency across regions, conflict resolution complexity

---

### If Compliance Required (GDPR, SOC2)
**Target gap:** No audit logging, data retention policies, or encryption at rest

**Solution:**
1. **Audit log table** (who accessed what, when)
2. **Data retention policies** (auto-delete events after 90 days)
3. **Encryption at rest** (PostgreSQL TDE, Redis encryption)
4. **Field-level encryption** for sensitive payload data
5. **Right to deletion** (cascade delete by workspace_id)

**Trade-off:** Performance overhead (encryption), storage cost (audit logs)
