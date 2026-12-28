# Service desk

[![CI](https://github.com/thiagoCardoso13/service-desk/actions/workflows/ci.yml/badge.svg)](https://github.com/thiagoCardoso13/service-desk/actions/workflows/ci.yml)

A help desk for incident tickets, with deadlines that count only working hours.
Angular 22, Spring Boot 4 and PostgreSQL.

**[Live demo](https://service-desk-mklj.onrender.com)**: sign in as `carla` (agent), `ana` (requester) or `elena` (manager), password `demo-pass-1`.
Free hosting: the first visit after a quiet spell can take a minute or more, and the data starts over.

![A ticket being worked on](docs/demo.gif)

## What it does

- People report problems; agents work on them; a manager assigns and sets priority.
- Every ticket has two targets: **first response** and **resolution**. They count Monday to
  Friday, 09:00 to 18:00 in Elche, skipping national holidays.
- The clock **pauses** while the team is waiting for the requester, and starts again when they reply.
- Internal notes are visible to staff only.

| Priority | First response | Resolution |
|---|---|---|
| P1 | 1 hour | 4 hours |
| P2 | 4 hours | 9 hours (one working day) |
| P3 | 9 hours | 27 hours |
| P4 | 18 hours | 45 hours |

## Problems worth solving

- **Lowering the priority must not erase a missed deadline**, but a mistaken escalation must be
  reversible. A deadline counts as missed for good only if it passed while that priority was in force.
- **Two people act on the same ticket.** Each change names the version it saw; the row is locked
  and the second one gets a conflict, keeping what they had typed.
- **A draft marked "internal" must never be published** by pressing an action button.
- **A requester asking for someone else's ticket** gets "not found", not "forbidden".

## How it is checked

- The working-hours calculator is compared with a slow minute-by-minute reference on 20,000
  random ranges in CI, across holidays and clock changes.
- API tests run against a real PostgreSQL (Testcontainers), including 30 rounds of two
  simultaneous changes to one ticket.
- Playwright drives several signed-in users in real browsers, and fails on any console error.
- [`scripts/mutation_check.py`](scripts/mutation_check.py) removes 24 rules one at a time; a test
  notices every one.

## Run it

```bash
docker compose up -d --build --wait
```

Open http://localhost:8090. All demo accounts use the password `demo-pass-1`:
`ana` and `bruno` (requesters), `carla` and `diego` (agents), `elena` (manager).

Tests:

```bash
(cd server && ./mvnw verify)
(cd web && npm ci && npx ng test --watch=false)
(cd e2e && npm ci && npx playwright install chromium && npx playwright test)
```

## Limits

A study project, not a product.

- Demo accounts with a public password; no user administration, sign-up or login rate limit.
- Only Spain's fixed national holidays and Good Friday; no regional or local ones.
- One office, one time zone. No email or attachments.
- The list shows the latest 200 tickets.
- `Dockerfile.demo` runs PostgreSQL inside the application container and keeps nothing. It exists
  for a free public demo only.
