# Plan: service desk (project 21)

A help desk for incident tickets with service-level deadlines that count only working hours.
It fills the one common gap in the portfolio: Angular.

## Scope
- Angular 22 (standalone components, signals, reactive forms, guards, interceptor).
- Spring Boot 4 + PostgreSQL REST API, which also serves the built Angular app.
- Session cookie login with CSRF protection. Three roles: requester, agent, manager.
- Ticket lifecycle: NEW, IN_PROGRESS, WAITING (on the requester), RESOLVED, CLOSED.
- SLA: first response and resolution targets per priority, counted Monday to Friday
  09:00-18:00 Europe/Madrid, skipping holidays, paused while WAITING.
- Optimistic locking: an update must name the version it saw (409 otherwise).
- Requesters see only their own tickets and never see internal notes.

## Verification
- SLA calculator compared with a minute-by-minute reference on random inputs.
- API tests against a real PostgreSQL (Testcontainers), including access rules.
- Angular unit tests; Playwright end-to-end tests against the real stack.
- Access and lifecycle rules removed one at a time to check a test notices.

## Out of scope
Email, attachments, user administration, per-customer calendars.
