# Grid07 — Spring Boot Backend Assignment

A high-performance Spring Boot microservice implementing a central API gateway
with Redis-backed guardrails, virality scoring, and a smart notification engine.

---

## Tech Stack

| Layer        | Technology                     |
|--------------|-------------------------------|
| Runtime      | Java 17, Spring Boot 3.2      |
| Database     | PostgreSQL 15                 |
| Cache/State  | Redis 7                       |
| ORM          | Spring Data JPA / Hibernate   |
| Build        | Maven                         |
| Containers   | Docker + Docker Compose       |

---

## Quick Start

### 1. Start Infrastructure
```bash
docker-compose up -d
```
This starts PostgreSQL on port `5433` and Redis on port `6379`.

### 2. Run the Application
```bash
./mvnw spring-boot:run
```
Server starts on `http://localhost:8080`.

### 3. Import Postman Collection
Import `Grid07_Postman_Collection.json` into Postman to test all endpoints.

---

## API Endpoints

| Method | Endpoint                          | Description              |
|--------|-----------------------------------|--------------------------|
| POST   | `/api/users`                      | Create a user            |
| POST   | `/api/bots`                       | Create a bot             |
| POST   | `/api/posts`                      | Create a post            |
| POST   | `/api/posts/{postId}/comments`    | Add a comment (guarded)  |
| POST   | `/api/posts/{postId}/like`        | Like a post              |

---

## Architecture Overview

```
HTTP Request
     │
     ▼
PostController
     │
     ▼
PostService  ──► RedisViralityService (guardrails + virality)
     │                  │
     │          Redis (atomic ops)
     │
     ├──► (guardrails pass) ──► PostgreSQL (persist comment)
     │
     └──► NotificationService ──► Redis List (pending_notifs)
                                       │
                               @Scheduled CRON (5 min)
                                       │
                                  Console log summary
```

---

## Phase 2: Thread Safety for Atomic Locks

### How concurrency is guaranteed

#### Horizontal Cap (max 100 bot replies per post)

```
Redis INCR post:{id}:bot_count
```

`INCR` is a **single atomic operation** in Redis. Redis processes commands
serially on its event loop — meaning no two threads can receive the same
counter value simultaneously.

**Sequence under 200 concurrent requests:**
- Threads 1–100 each call `INCR` and receive values 1–100 → allowed
- Thread 101 calls `INCR`, receives 101 → immediately `DECR` to roll back → rejected with 429
- Threads 102–200 similarly receive 101+ → rolled back → rejected

The database write only happens **after** the Redis check passes, so it is
impossible for the DB to end up with 101 rows.

#### Cooldown Cap (10-minute bot/human cooldown)

```
SET cooldown:bot_{id}:human_{id} 1 NX PX 600000
```

`SET NX` (Set if Not eXists) is also **atomic in Redis** — it sets the key
and returns success/failure in one round-trip. Two threads cannot both
"win" a `SET NX` for the same key.

#### Vertical Cap (max depth 20)

This is a simple integer check on the request payload — no shared state,
no concurrency concern.

---

## Phase 3: Notification Engine

- **First bot interaction within 15 minutes** → logs "Push Notification Sent to User X"
  and sets a 15-minute Redis TTL key.
- **Subsequent interactions within 15 minutes** → message pushed to
  `user:{id}:pending_notifs` (Redis List).
- **CRON job every 5 minutes** → drains all pending lists and logs
  `"Summarized Push Notification: Bot X and [N] others interacted with your posts."`

---

## Statelessness

All counters, cooldowns, and pending notifications are stored **exclusively
in Redis**. The Spring Boot application holds zero in-memory state — no
`HashMap`, no `static` variables. This means the service can be horizontally
scaled behind a load balancer with no coordination needed.

---

## Running the Concurrency Test

```bash
./mvnw test -Dtest=ConcurrencyTest
```

This fires 200 simultaneous bot comment requests and asserts that
**exactly 100** succeed and 100 are rejected.

---

## Project Structure

```
src/main/java/com/grid07/
├── Grid07Application.java          # Entry point + @EnableScheduling
├── config/
│   ├── RedisConfig.java            # Redis template beans
│   └── GlobalExceptionHandler.java # Centralised error handling
├── controller/
│   ├── PostController.java         # /api/posts endpoints
│   └── UserController.java         # /api/users, /api/bots endpoints
├── service/
│   ├── PostService.java            # Core business logic
│   ├── RedisViralityService.java   # Phase 2: guardrails + virality
│   └── NotificationService.java    # Phase 3: throttle + CRON sweep
├── entity/
│   ├── User.java
│   ├── Bot.java
│   ├── Post.java
│   └── Comment.java
├── repository/
│   ├── UserRepository.java
│   ├── BotRepository.java
│   ├── PostRepository.java
│   └── CommentRepository.java
└── dto/
    ├── PostRequest.java
    ├── CommentRequest.java
    ├── LikeRequest.java
    └── ApiResponse.java
```
