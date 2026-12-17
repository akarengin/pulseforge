# Current Architecture

## Data Model

```mermaid
erDiagram
    WORKSPACE ||--o{ PROJECT : contains
    WORKSPACE ||--o{ WORKSPACE_MEMBERSHIP : has
    WORKSPACE ||--o{ EVENT : scopes
    
    USER ||--o{ WORKSPACE_MEMBERSHIP : joins
    USER ||--o{ PROJECT_MEMBERSHIP : joins
    
    PROJECT ||--o{ EVENT : receives
    PROJECT ||--o{ PROJECT_MEMBERSHIP : has
    PROJECT ||--o{ API_KEY : authenticates
    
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
        string type
        jsonb payload
        string idempotency_key
        timestamp timestamp
    }
```

---

## Entity Relationships

### Workspace (Tenant Boundary)
- **Purpose:** Isolates data per customer
- **Key constraint:** `name` is globally unique
- **Relationships:**
  - `1:N` with `Project` (cascade delete)
  - `1:N` with `WorkspaceMembership` (cascade delete)
  - `1:N` with `Event` (cascade delete)

### User (Global Identity)
- **Purpose:** Represents a person across all workspaces
- **Key constraint:** `email` is globally unique
- **Relationships:**
  - `1:N` with `WorkspaceMembership` (cascade delete)
  - `1:N` with `ProjectMembership` (cascade delete)

### WorkspaceMembership (Coarse-Grained RBAC)
- **Purpose:** Gates who belongs to a workspace (tenant)
- **Key constraint:** `UNIQUE(workspace_id, user_id)` — one role per user per workspace
- **Roles:** `OWNER`, `ADMIN`, `MEMBER`
- **Prerequisite:** User must have workspace membership before joining any project in that workspace
- **Relationships:**
  - `N:1` with `Workspace` (cascade delete)
  - `N:1` with `User` (cascade delete)

### Project (Sub-Tenant Grouping)
- **Purpose:** Organizes events within a workspace
- **Key constraint:** `workspace_id` FK ensures project belongs to exactly one workspace
- **Relationships:**
  - `N:1` with `Workspace` (cascade delete)
  - `1:N` with `Event` (cascade delete)
  - `1:N` with `ProjectMembership` (cascade delete)
  - `1:N` with `ApiKey` (cascade delete)

### ProjectMembership (Fine-Grained RBAC)
- **Purpose:** Gates what users can do inside a project
- **Key constraint:** `UNIQUE(project_id, user_id)` — one role per user per project
- **Roles:** `MANAGER`, `CONTRIBUTOR`, `VIEWER`
- **Prerequisite:** User must be a `WorkspaceMembership` member before joining project
- **Relationships:**
  - `N:1` with `Project` (cascade delete)
  - `N:1` with `User` (cascade delete)

### ApiKey (Machine Authentication)
- **Purpose:** Authenticates event-ingestion requests for one project
- **Key constraint:** `key_hash` is globally unique (SHA-256 hashed)
- **Relationships:**
  - `N:1` with `Project` (cascade delete)

### Event (Ingested Data)
- **Purpose:** Stores raw events from clients
- **Key constraints:**
  - `workspace_id` FK (tenant isolation)
  - `project_id` FK (sub-tenant scoping)
  - `UNIQUE(workspace_id, idempotency_key)` (deduplication)
- **Indexes:**
  - `(workspace_id, project_id, timestamp DESC)` — primary query pattern
  - `(project_id)` — project-only queries
- **Relationships:**
  - `N:1` with `Workspace` (cascade delete)
  - `N:1` with `Project` (cascade delete)

---

## Multi-Tenancy Isolation

### Enforcement Points

1. **Repository Layer (Primary)**
   - All `EventRepository` queries include `workspace_id` AND `project_id` filters
   - No method allows querying events without workspace scope
   - Example: `findByWorkspace_IdAndProject_Id(workspaceId, projectId)`

2. **Authentication Layer**
   - API key auth: `ApiKeyFilter` resolves a project identity from `X-API-Key`
   - JWT auth: `JwtAuthFilter` resolves a user from the Bearer token
   - API keys are checked against both path IDs: `{workspaceId}` and `{projectId}`

3. **Service Layer**
   - `WorkspaceAuthorizationService` checks current workspace membership and role
   - `ProjectAuthorizationService` checks workspace and project policy for each operation
   - Membership mutations use controller-level `@PreAuthorize` checks

4. **Database Level**
   - Foreign key constraints prevent orphaned records
   - Cascade delete ensures workspace deletion removes all related data
   - Project deletion cascades to its API keys
   - Unique constraints prevent duplicate memberships

---

## Request Flows

### Flow 1: Event Ingestion (POST /api/workspaces/{wid}/projects/{pid}/events)

```mermaid
sequenceDiagram
    participant C as Client
    participant F as ApiKeyFilter and JwtAuthFilter
    participant Auth as ProjectAuthorizationService
    participant Ctrl as Controller
    participant Pub as EventPublisher
    participant R as Redis
    participant Q as RabbitMQ
    participant Con as EventConsumer
    participant Svc as EventPersistenceService
    participant DB as PostgreSQL
    
    C->>F: POST /events + X-API-Key or Bearer JWT
    alt API key
        F->>F: Hash key and resolve project identity
        F->>F: Match workspaceId and projectId from path
        F->>Ctrl: Set ApiKeyPrincipal
    else JWT
        F->>F: Validate JWT and resolve user
        F->>Ctrl: Set UserPrincipal
    end
    Ctrl->>Auth: canIngestEvents(wid, pid, principal)
    Auth->>Auth: Check workspace role, project role, or exact project key
    Auth->>Ctrl: Allow authorized ingestion
    
    Ctrl->>Pub: publishEvent(EventMessage)
    Pub->>DB: Validate project exists
    Pub->>R: checkAndSet(workspace_id, idempotencyKey)
    alt Key already exists
        Pub->>C: 202 Accepted (duplicate)
    else Key is new
        Pub->>Q: Publish EventMessage
        Pub->>C: 202 Accepted
        Q->>Con: Consume message
        Con->>Svc: persist(workspace_id, project_id, request)
        Svc->>DB: saveAndFlush(event)
        alt Duplicate idempotency_key
            DB-->>Svc: DataIntegrityViolationException
            Svc-->>Con: Exception
            Con->>Con: Log WARN
            Con->>Q: basicAck (no DLQ)
        else Success
            DB->>Svc: Event saved
            Svc->>Con: Return event
            Con->>Q: basicAck
        end
    end
```

**Key Points:**
- Workspace isolation enforced at every layer
- API keys are bound to one project and cannot be used to read projects or events
- JWT users need workspace administrator privileges or a project role that permits ingestion
- Idempotency guaranteed by Redis (fast path) + DB constraint (safety net)
- Async processing decouples ingestion from persistence
- Manual ACK ensures no message loss

---

### Flow 2: Analytics Query (GET /api/workspaces/{wid}/projects/{pid}/events)

```mermaid
sequenceDiagram
    participant C as Client
    participant F as JwtAuthFilter
    participant Auth as ProjectAuthorizationService
    participant Ctrl as Controller
    participant Svc as EventQueryService
    participant Repo as EventRepository
    participant DB as PostgreSQL
    participant M as EventMapper
    
    C->>F: GET /events + Bearer JWT
    F->>F: Validate JWT signature
    F->>F: Extract userId
    F->>DB: Query users by userId
    F->>Ctrl: Set UserPrincipal
    
    Ctrl->>Auth: canReadEvents(wid, pid, principal)
    Auth->>Auth: Check current workspace and project membership
    Auth->>Ctrl: Allow read; API-key principals are denied
    Ctrl->>Svc: getEventsByWorkspaceAndProject(wid, pid)
    Svc->>Repo: findByWorkspace_IdAndProject_Id(wid, pid)
    Repo->>DB: SELECT * FROM events WHERE workspace_id=? AND project_id=?
    DB->>Repo: Result set (using index)
    Repo->>M: Convert to DTOs
    M->>Ctrl: EventResponse list
    Ctrl->>C: 200 OK
```

**Key Points:**
- JWT auth identifies user
- Reads require workspace membership and project membership, unless the user is a workspace administrator
- API keys cannot read events
- Path workspace_id + project_id determine scope
- Repository enforces workspace isolation
- No cross-tenant data leakage possible

---

### Flow 3: Add User to Workspace (POST /api/workspaces/{wid}/members)

```mermaid
sequenceDiagram
    participant C as Client
    participant F as JwtAuthFilter
    participant Auth as WorkspaceAuthorizationService
    participant Ctrl as WorkspaceMembershipController
    participant Svc as WorkspaceMembershipService
    participant DB as PostgreSQL
    
    C->>F: POST /members + Bearer JWT
    F->>Ctrl: Set UserPrincipal
    
    Ctrl->>Auth: Check caller role and requested role
    Auth->>Ctrl: Allow only authorized OWNER/ADMIN changes
    Ctrl->>Svc: addUserToWorkspace(wid, userId, role)
    Svc->>DB: Fetch Workspace by wid
    Svc->>DB: Fetch User by userId
    Svc->>DB: Check no existing membership
    Svc->>DB: INSERT workspace_membership
    Svc->>Ctrl: Return membership
    Ctrl->>C: 201 Created
```

**Key Points:**
- Only workspace owners and admins can manage members; admins cannot grant OWNER
- A workspace must retain at least one OWNER
- Workspace membership is prerequisite for project membership
- Unique constraint prevents duplicate memberships
- Cascade delete ensures cleanup

---

### Flow 4: Add User to Project (POST /api/workspaces/{wid}/projects/{pid}/members)

```mermaid
sequenceDiagram
    participant C as Client
    participant F as JwtAuthFilter
    participant Auth as ProjectAuthorizationService
    participant Ctrl as ProjectMembershipController
    participant Svc as ProjectMembershipService
    participant WSvc as WorkspaceMembershipService
    participant DB as PostgreSQL
    
    C->>F: POST /members + Bearer JWT
    F->>Ctrl: Set UserPrincipal
    
    Ctrl->>Auth: Check manager/admin permissions and requested role
    Ctrl->>Svc: addUserToProject(wid, pid, userId, role)
    Svc->>DB: Fetch Project by wid + pid
    Svc->>DB: Fetch User by userId
    Svc->>WSvc: isMember(wid, userId)
    alt Not workspace member
        WSvc-->>Svc: false
        Svc-->>Ctrl: IllegalStateException
    else Is workspace member
        WSvc->>Svc: true
        Svc->>DB: Check no existing project membership
        Svc->>DB: INSERT project_membership
        Svc->>Ctrl: Return membership
        Ctrl->>C: 201 Created
    end
```

**Key Points:**
- Workspace administrators can manage project members; project managers can grant CONTRIBUTOR or VIEWER
- Project managers cannot grant or modify another MANAGER role
- Enforces workspace membership prerequisite
- Prevents users from joining projects without workspace access
- Unique constraint prevents duplicate memberships

---

## Authentication & Authorization

### API Key Authentication (Project-Scoped Ingestion)

**Header:** `X-API-Key: <plaintext-key>`

**Flow:**
1. `ApiKeyFilter` extracts header
2. `ApiKeyService` hashes the key with SHA-256 and looks up the stored hash
3. The key resolves to a `ProjectIdentity(workspaceId, projectId)`
4. The filter checks the request path's workspace and project IDs against that identity
5. Set `ApiKeyPrincipal` in `SecurityContextHolder`

**Result:** Request authenticated for one project, not as a user or an entire workspace

**Use Case:** Event ingestion for the project associated with the key. API-key principals cannot read projects or events.
Project API-key creation and revocation are restricted to workspace owners/admins; the secret is shown only when issued.

---

### JWT Authentication (User Requests)

**Header:** `Authorization: Bearer <jwt-token>`

**Flow:**
1. `JwtAuthFilter` extracts Bearer token
2. Validate JWT signature and expiry
3. Extract `userId` from token subject
4. Resolve the current user through `JwtUserLookup`
5. Set `UserPrincipal` in `SecurityContextHolder`

**Result:** Request authenticated as user

**Use Case:** Login-protected workspace, project, membership, and analytics endpoints. Authorization uses current database-backed membership roles rather than role claims in the token.

---

### Authorization Policy

`SecurityConfig` permits unauthenticated `POST /auth/login`, `POST /api/users`, actuator requests, and the local/test-only `/admin/**` controller. Workspace API routes require authentication; method-level `@PreAuthorize` checks apply the operation-specific policy.

Providing both `X-API-Key` and a Bearer token is rejected with `400 Bad Request`. `permitAll()` bypasses the route authorization requirement, not the custom authentication filters; invalid or conflicting credentials can still be rejected.

**Workspace roles:** `OWNER`, `ADMIN`, `MEMBER`
- Owners and admins can manage workspace members and administer projects.
- Owners can grant `OWNER`; admins cannot grant or modify an owner's role.
- Workspace membership changes preserve at least one owner.
- Members can read workspace resources they belong to and access only their assigned projects.

**Project roles:** `MANAGER`, `CONTRIBUTOR`, `VIEWER`
- Workspace owners/admins can manage project members and assign project roles.
- Project managers can manage project members, but can assign only `CONTRIBUTOR` or `VIEWER` and cannot change or remove another manager.
- Project reads and event reads require workspace membership plus project membership, unless the caller is a workspace owner/admin.
- Event ingestion is allowed to workspace owners/admins, project managers/contributors, and an API key whose project exactly matches the request.
- `VIEWER` can read an assigned project but cannot ingest events.

---

## Async Processing

### RabbitMQ Configuration

**Queue:** `events.queue`
**Exchange:** `events.exchange`
**Routing Key:** `events.routing.key`
**Dead Letter Queue:** `events.dlq`
**Dead Letter Exchange:** `events.dlx`

**Acknowledgment Mode:** Manual (explicit ACK/NACK)
**Prefetch Count:** 10 (process 10 messages concurrently per worker)

### Message Flow

```
EventPublisher
    ↓ (publishes EventMessage)
RabbitMQ (events.queue)
    ↓ (consumed by)
EventConsumer
    ↓ (processes)
EventPersistenceService
    ↓ (persists to)
PostgreSQL (events table)
    ↓ (on success)
basicAck() → message removed from queue
    ↓ (on failure)
basicNack(requeue=false) → message routed to DLQ
```

### Failure Handling

**Duplicate Idempotency Key:**
- `DataIntegrityViolationException` caught in `EventConsumer`
- Logged as WARN (not an error)
- Message ACKed (removed from queue)
- No DLQ routing

**Other Exceptions:**
- Logged as ERROR
- Message NACKed with `requeue=false`
- Routed to Dead Letter Queue for manual inspection

---

## Idempotency (Day 5)

### Two-Layer Deduplication

**Layer 1: Redis (Fast Path)**
- `IdempotencyService.checkAndSet(workspaceId, idempotencyKey)`
- Uses `SET NX EX 3600` (set if not exists, expire in 1 hour)
- Returns `true` if key was new, `false` if already existed
- Catches client retries before they hit the queue

**Layer 2: Database (Safety Net)**
- `UNIQUE(workspace_id, idempotency_key)` constraint on events table
- Catches broker redelivery (message redelivered after crash-before-ACK)
- `DataIntegrityViolationException` indicates duplicate

### Compensation Logic

**If Redis reservation succeeds but RabbitMQ publish fails:**
1. `EventPublisher` catches exception
2. Calls `IdempotencyService.delete(workspaceId, idempotencyKey)`
3. Rethrows exception
4. Client retries with same key (key is no longer reserved)

**If Redis is unavailable:**
1. `IdempotencyService.checkAndSet()` throws exception
2. `EventPublisher` logs WARN and proceeds (fail-open)
3. DB unique constraint becomes the only dedup layer
4. System remains functional but slower

---

## Module Structure

```
src/main/java/com/akarengin/pulseforge/
├── common/
│   ├── entity/
│   │   └── User.java
│   ├── exception/
│   │   ├── GlobalExceptionHandler.java
│   │   └── ResourceNotFoundException.java
│   ├── security/
│   │   ├── ApiKeyFilter.java
│   │   ├── ApiKeyPrincipal.java
│   │   ├── ApiKeyValidator.java
│   │   ├── JwtAuthFilter.java
│   │   ├── JwtUserLookup.java
│   │   ├── JwtService.java
│   │   ├── JwtConfig.java
│   │   ├── JwtProperties.java
│   │   ├── ProjectIdentity.java
│   │   ├── SecurityConfig.java
│   │   ├── SecurityErrorWriter.java
│   │   └── UserPrincipal.java
│   └── config/
│       └── JacksonConfig.java
│
├── workspace/
│   ├── entity/
│   │   ├── Workspace.java
│   │   ├── WorkspaceMembership.java
│   │   └── WorkspaceRole.java
│   ├── repository/
│   │   ├── WorkspaceRepository.java
│   │   └── WorkspaceMembershipRepository.java
│   ├── service/
│   │   ├── WorkspaceService.java
│   │   ├── WorkspaceMembershipService.java
│   │   └── WorkspaceAuthorizationService.java
│   ├── controller/
│   │   ├── WorkspaceController.java
│   │   └── WorkspaceMembershipController.java
│   ├── dto/
│   │   ├── WorkspaceRequestDTO.java
│   │   ├── WorkspaceMembershipRequest.java
│   │   └── WorkspaceMembershipResponse.java
│   └── mapper/
│       └── WorkspaceMembershipMapper.java
│
├── project/
│   ├── entity/
│   │   ├── Project.java
│   │   ├── ProjectMembership.java
│   │   ├── ProjectRole.java
│   │   └── ApiKey.java
│   ├── repository/
│   │   ├── ProjectRepository.java
│   │   ├── ProjectMembershipRepository.java
│   │   └── ApiKeyRepository.java
│   ├── service/
│   │   ├── ProjectService.java
│   │   ├── ProjectMembershipService.java
│   │   ├── ProjectAuthorizationService.java
│   │   └── ApiKeyService.java
│   ├── controller/
│   │   ├── ProjectController.java
│   │   ├── ProjectMembershipController.java
│   │   ├── ProjectApiKeyController.java
│   │   └── AdminController.java (local/test profiles only)
│   ├── dto/
│   │   ├── ProjectRequest.java
│   │   ├── ProjectResponse.java
│   │   ├── ProjectMembershipRequest.java
│   │   └── ProjectMembershipResponse.java
│   └── mapper/
│       ├── ProjectMapper.java
│       └── ProjectMembershipMapper.java
│
├── ingestion/
│   ├── entity/
│   │   └── Event.java
│   ├── repository/
│   │   └── EventRepository.java
│   ├── service/
│   │   ├── EventPublisher.java
│   │   ├── EventPersistenceService.java
│   │   ├── EventQueryService.java
│   │   └── IdempotencyService.java
│   ├── controller/
│   │   └── EventIngestionController.java
│   ├── dto/
│   │   ├── EventRequest.java
│   │   ├── EventMessage.java
│   │   └── EventResponse.java
│   ├── mapper/
│   │   └── EventMapper.java
│   └── config/
│       └── RabbitConfig.java
│
├── processing/
│   └── EventConsumer.java
│
└── user/
    ├── entity/ (in common/)
    ├── repository/
    │   └── UserRepository.java
    ├── service/
    │   └── UserService.java
    ├── controller/
    │   ├── AuthController.java
    │   └── UserController.java
    └── dto/
        ├── UserRequest.java
        ├── UserResponse.java
        ├── auth/
        │   ├── LoginRequest.java
        │   └── LoginResponse.java
```

### Module Boundaries (ArchUnit Enforced)

- **common** → no upstream domain dependencies
- **user** → no peer domain dependencies
- **workspace** → depends on common, user.service only
- **project** → depends on common, user.service, workspace.service only
- **project** uses `WorkspaceAuthorizationService` for workspace policy; it does not access workspace repositories
- **ingestion** → depends on common, workspace.service, project.service only
- **processing** → depends on common, ingestion.dto only (RabbitMQ is contract)

---

## Database Migrations

| Version | Day | Purpose |
|---------|-----|---------|
| V1 | Day 1 | Create `events` table |
| V2 | Day 2 | Create `workspaces`, `users`, `projects` tables |
| V3 | Day 2 | Add `workspace_id` to `events` |
| V4 | Day 2 | Create `workspace_memberships`, `project_memberships` tables |
| V5 | Day 2 | Add `project_id` to `events` |
| V6 | Day 3 | Create `api_keys` table |
| V7 | Day 5 | Add `idempotency_key` to `events` |
| V8 | Authorization update | Move API keys from workspaces to projects and delete legacy keys; issue new project-scoped keys |

---

## Key Design Decisions

### Why UUID Instead of Bigint?
- Distributed systems friendly (no sequence coordination)
- No ID leakage (sequential IDs reveal data volume)
- Collision-free across multiple instances

### Why Async Ingestion?
- Decouples write path from processing
- Handles traffic spikes (queue absorbs bursts)
- Graceful degradation (API stays responsive if DB slow)
- Trade-off: Eventual consistency (1-2 second delay)

### Why Two Auth Modes?
- API keys for machine event ingestion (project-scoped)
- JWT for user queries (user-scoped)
- Different trust models, different principals

### Why Dual-Layer Idempotency?
- Redis fast-path catches client retries (2ms)
- DB constraint catches broker redelivery (safety net)
- Fail-open: if Redis down, DB constraint still prevents duplicates

### Why Manual RabbitMQ ACK?
- Explicit control over message lifecycle
- No silent data loss on consumer crash
- Failed messages preserved in DLQ for replay

---

## What's NOT Implemented Yet

- **Day 7:** Caching layer (Redis for API key lookups)
- **Day 8:** Rate limiting (token bucket per tenant)
- **Day 9:** Observability (metrics, structured logs)
- **Day 10:** Error handling (global exception handler enhancements)
- **Day 11:** Query optimization (event aggregations table)
- **Day 12:** Security audit (secrets externalization, security headers)
- **Day 13:** Dockerization (Dockerfile, docker-compose)
- **Day 14:** Load testing (k6 scripts)
- **Day 15:** Refactoring (code cleanup)
- **Day 16:** ARCHITECTURE.md (design documentation)

---

## Testing Strategy

### Unit Tests
- Service layer logic (mocked repositories)
- Mapper transformations
- Utility functions

### Integration Tests (Testcontainers)
- PostgreSQL, RabbitMQ, Redis containers
- End-to-end flows (ingestion, queries)
- Idempotency (both dedup paths)
- Workspace isolation
- Auth failures

### Architecture Tests (ArchUnit)
- Module boundary enforcement
- No cross-module imports violating rules

---

## Previous Steps

1. **Day 1:** Implement minimal working system (Spring Boot setup, Flyway migration, and synchronous event ingestion)
2. **Day 2:** Establish multi-tenancy foundation and two-level RBAC data model (Workspace/Project hierarchy, memberships, and scoped event queries)
3. **Day 3:** Introduce API key authentication (SHA-256 key hashing, `ApiKeyFilter`, `ApiKeyPrincipal`, and workspace path validation); V8 later scopes keys to one project and invalidates legacy keys
4. **Day 3.5:** Refactor to modular monolith structure (carve out domain packages, isolate `common`, and ArchUnit boundary enforcement)
5. **Day 4:** Add RabbitMQ async processing (`EventPublisher`, `EventConsumer`, manual ACK/NACK, and dead-letter exchange)
6. **Day 5:** Implement dual-layer idempotency (Redis fast-path TTL check and DB `(workspace_id, idempotency_key)` unique constraint)
7. **Day 6:** Write comprehensive integration tests (Testcontainers for Postgres/RabbitMQ/Redis and multi-tenancy isolation suites)
8. **Day 6.5:** Add JWT authentication and database-backed role authorization for user endpoints (`/auth/login`, workspace/project membership policies, and guarded membership changes)
