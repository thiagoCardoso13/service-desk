create table users (
    id            bigint generated always as identity primary key,
    username      text not null unique,
    display_name  text not null,
    role          text not null check (role in ('REQUESTER', 'AGENT', 'MANAGER')),
    password_hash text not null
);

create table tickets (
    id                bigint generated always as identity primary key,
    title             text not null,
    description       text not null,
    priority          text not null check (priority in ('P1', 'P2', 'P3', 'P4')),
    status            text not null check (status in ('NEW', 'IN_PROGRESS', 'WAITING', 'RESOLVED', 'CLOSED')),
    requester_id      bigint not null references users,
    assignee_id       bigint references users,
    version           integer not null default 0,
    created_at        timestamptz not null,
    first_response_at timestamptz,
    resolved_at       timestamptz,
    waiting_since     timestamptz,
    paused_seconds    bigint not null default 0 check (paused_seconds >= 0),
    priority_set_at   timestamptz not null,
    -- set when a target was missed under a priority that is about to be replaced
    response_missed   boolean not null default false,
    resolution_missed boolean not null default false,
    check ((status = 'WAITING') = (waiting_since is not null)),
    check ((status in ('RESOLVED', 'CLOSED')) = (resolved_at is not null))
);

create table comments (
    id         bigint generated always as identity primary key,
    ticket_id  bigint not null references tickets,
    author_id  bigint not null references users,
    body       text not null,
    internal   boolean not null,
    created_at timestamptz not null
);

create index on tickets (requester_id);
create index on comments (ticket_id);
