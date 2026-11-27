# Shop-Events

An event-driven order system built with Spring Boot, Kafka, Redis, PostgreSQL, Docker and Kubernetes.

## Why this project exists

This is a hands-on learning project. The goal was not to build a shop, but to practise the patterns when running backend
services in production:

- how services talk to each other through **Kafka** without losing or duplicating messages,
- how **Redis** is used for caching, rate limiting and deduplication, and what happens when it fails,
- how services are packaged with **Docker** and run on **Kubernetes**,
- how all of it is tested and shipped automatically.

Every pattern here exists to solve a real failure mode: a crash between two writes, a message delivered twice,
a cache serving stale data, a bad release reaching users. Each one was built, broken on purpose and verified.

## What it does

A customer places an order. Three independent services cooperate, only through Kafka events, to decide whether the
order can be fulfilled and to notify the customer.

```mermaid
flowchart LR
    C[Client] -->|POST /orders| O[order-service]
    O -->|OrderPlaced| K1[(order-events)]
    K1 --> I[inventory-service]
    I -->|StockReserved / StockRejected| K2[(inventory-events)]
    K2 --> O
    O -->|OrderConfirmed / OrderRejected| K1
    K1 --> N[notification-service]
    O --- PG1[(Postgres: orders)]
    O --- R[(Redis)]
    I --- PG2[(Postgres: inventory)]
    N --- R
```

1. **order-service** saves the order as `PENDING` and returns `202 Accepted` immediately.
2. **inventory-service** reserves stock (or rejects the order) and publishes the result.
3. **order-service** marks the order `CONFIRMED` or `REJECTED`.
4. **notification-service** "emails" the customer with the outcome.

The client sees the final status a moment later by polling `GET /orders/{id}`. This is eventual consistency:
no service waits on another, and any service can be down for a while without orders being lost.

## Services

| Service              | Port | Owns                     | Role                                            |
|----------------------|------|--------------------------|-------------------------------------------------|
| order-service        | 8081 | Postgres `orders`, Redis | REST API, order lifecycle, cache, rate limiting |
| inventory-service    | 8082 | Postgres `inventory`     | Stock reservation                               |
| notification-service | 8083 | Redis                    | Customer notifications                          |

Each service owns its own database. Services share events, never tables or code.

## Shared modules

| Module          | Purpose                                                                                    |
|-----------------|--------------------------------------------------------------------------------------------|
| `events`        | The event contract: records such as `OrderPlaced`, topic names, header names               |
| `outbox`        | Transactional outbox and processed-event tracking, as a Spring Boot auto-configuration     |
| `kafka-support` | One consumer error policy for all services: retries with backoff, then a dead letter topic |

## Patterns implemented

**Kafka**

- **Transactional outbox**: the business change and its event are saved in one database transaction; a relay
  publishes the event afterwards. No lost events if Kafka or the app fails mid-way.
- **Idempotent consumers**: every event carries an `eventId`; duplicates are detected and skipped, so a
  redelivered message never reserves stock twice.
- **Saga (choreography)**: a multi-service business flow without a distributed transaction.
- **Keys and partitions**: all events for one order share its id as the key, so they are processed in order.
- **Retries and dead letter topics**: transient failures are retried with exponential backoff; permanent
  failures go to a per-consumer DLT (`<topic>.<service>.DLT`) instead of blocking or being lost.

**Redis**

- **Caching**: `GET /orders/{id}` is cached, but only for final (immutable) orders, with transaction-aware eviction.
- **Rate limiting**: 5 orders per minute per customer, using an atomic Lua script, returning `429` with `Retry-After`.
- **Deduplication**: notification-service uses Redis to send each email at most once.
- **Graceful degradation**: if Redis is down, reads fall back to the database and orders are still accepted.

**Data**

- **PostgreSQL with Flyway** migrations; conditional `UPDATE ... WHERE available >= qty` prevents overselling
  under concurrency.

## Running it

**Prerequisites:** Docker Desktop, JDK 21. Maven is included through the wrapper (`mvnw`).

```bash
cp .env.example .env                              # local database credentials
docker compose up -d                              # Postgres, Redis, Kafka, Kafka UI
docker compose --profile apps up -d --build       # the three services
```

Place an order:

```bash
curl -X POST http://localhost:8081/orders \
  -H "Content-Type: application/json" \
  -d '{"customerId":"c1","sku":"BOOK-1","quantity":2}'
```

Useful addresses: Kafka UI at http://localhost:8090, stock levels at http://localhost:8082/stock.

### Tests

```bash
./mvnw verify
```

Integration tests use **Testcontainers** to start real Postgres, Kafka and Redis in throwaway containers.
Each service is tested on its own, with the other services simulated by publishing their events.

### Kubernetes

The `k8s/` folder runs the services on a local Kubernetes cluster (Docker Desktop), while Postgres, Redis and
Kafka stay in Docker Compose as stand-ins for managed cloud services.

```bash
kubectl apply -f k8s/platform/              # GatewayClass (requires Envoy Gateway installed)
kubectl apply -k k8s/overlays/local         # all services, config and routes
```

It covers Deployments with liveness, readiness and startup probes, zero-downtime rolling updates and rollbacks,
the Gateway API (Envoy Gateway) as the entry point, a HorizontalPodAutoscaler, and Kustomize with `local` and
`prod` overlays.

## Docker and delivery

- One parameterized, multi-stage **Dockerfile** for all services, using Spring Boot layered jars, a non-root
  user and a health check.
- **Docker Compose** with profiles, shared YAML anchors, restart policies and log rotation.
- **GitHub Actions** runs all tests on every push and, on `main`, builds and pushes one image per service to
  GitHub Container Registry, tagged with the commit SHA.

## Project structure

```
shop-events/
|-- events/                  shared event contract
|-- outbox/                  transactional outbox library
|-- kafka-support/           Kafka error handling library
|-- order-service/
|-- inventory-service/
|-- notification-service/
|-- docker/                  Postgres init script
|-- k8s/                     Kubernetes manifests (platform, base, overlays)
|-- Dockerfile               one image definition for every service
|-- docker-compose.yml
|-- .github/workflows/       CI pipeline
```

## Tech stack

Java 21 · Spring Boot 3.5 · Apache Kafka 3.9 (KRaft) · Redis 7.4 · PostgreSQL 17 · Flyway · Docker ·
Docker Compose · Kubernetes · Envoy Gateway · Kustomize · Testcontainers · GitHub Actions
