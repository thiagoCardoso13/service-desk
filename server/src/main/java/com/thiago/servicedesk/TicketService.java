package com.thiago.servicedesk;

import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.CONFLICT;
import static org.springframework.http.HttpStatus.FORBIDDEN;
import static org.springframework.http.HttpStatus.NOT_FOUND;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

/** Every rule about who may do what to a ticket lives here. */
@Service
class TicketService {
    enum Action { START, WAIT, RESUME, RESOLVE, REOPEN, CLOSE }

    record TicketView(Ticket ticket, Sla response, Sla resolution, List<Action> actions) {}

    record Comment(long id, String author, String body, boolean internal, Instant createdAt) {}

    private static final String SELECT = """
            select t.*, r.display_name as requester, a.display_name as assignee
            from tickets t
            join users r on r.id = t.requester_id
            left join users a on a.id = t.assignee_id
            """;

    private final JdbcClient db;
    private final Users users;
    private final BusinessCalendar calendar;
    private final Clock clock;

    TicketService(JdbcClient db, Users users, BusinessCalendar calendar, Clock clock) {
        this.db = db;
        this.users = users;
        this.calendar = calendar;
        this.clock = clock;
    }

    List<TicketView> list(User user) {
        var query = user.isStaff()
                ? db.sql(SELECT + "order by t.id desc limit 200")
                : db.sql(SELECT + "where t.requester_id = ? order by t.id desc limit 200").param(user.id());
        return query.query(TicketService::map).list().stream().map(t -> view(user, t)).toList();
    }

    TicketView get(User user, long id) {
        return view(user, visible(user, id, false));
    }

    List<Comment> comments(User user, long id) {
        visible(user, id, false);
        String filter = user.isStaff() ? "" : "and not c.internal ";
        return db.sql("""
                        select c.id, u.display_name, c.body, c.internal, c.created_at
                        from comments c join users u on u.id = c.author_id
                        where c.ticket_id = ? %sorder by c.id""".formatted(filter))
                .param(id)
                .query((rs, n) -> new Comment(rs.getLong("id"), rs.getString("display_name"),
                        rs.getString("body"), rs.getBoolean("internal"), instant(rs, "created_at")))
                .list();
    }

    @Transactional
    TicketView create(User user, String title, String description, Priority priority) {
        // requesters cannot mark their own ticket as an emergency
        Priority effective = !user.isStaff() && priority == Priority.P1 ? Priority.P2 : priority;
        Instant now = now();
        long id = db.sql("""
                        insert into tickets (title, description, priority, status, requester_id, created_at,
                                             priority_set_at)
                        values (?, ?, ?, 'NEW', ?, ?, ?) returning id""")
                .params(title, description, effective.name(), user.id(), timestamp(now), timestamp(now))
                .query(Long.class).single();
        return get(user, id);
    }

    @Transactional
    TicketView act(User user, long id, Action action, int version, String comment) {
        Ticket t = locked(user, id, version);
        if (!allowed(user, t).contains(action)) {
            throw error(user.isStaff() ? CONFLICT : FORBIDDEN, "That action is not available on this ticket");
        }
        boolean needsComment = action == Action.WAIT || action == Action.RESOLVE;
        if (needsComment && (comment == null || comment.isBlank())) {
            throw error(BAD_REQUEST, "Say something to the requester: a comment is required");
        }
        Instant now = now();
        if (comment != null && !comment.isBlank()) {
            insertComment(t.id(), user, comment, false, now);
        }
        Ticket.Status status = switch (action) {
            case START, RESUME, REOPEN -> Ticket.Status.IN_PROGRESS;
            case WAIT -> Ticket.Status.WAITING;
            case RESOLVE -> Ticket.Status.RESOLVED;
            case CLOSE -> Ticket.Status.CLOSED;
        };
        Long assignee = action == Action.START && t.assigneeId() == null ? user.id() : t.assigneeId();
        Instant firstResponse = t.firstResponseAt();
        if (firstResponse == null && needsComment) {
            firstResponse = now;
        }
        move(t, status, assignee, firstResponse, now);
        return get(user, id);
    }

    @Transactional
    TicketView comment(User user, long id, String body, boolean internal) {
        Ticket t = visible(user, id, true);
        if (t.status() == Ticket.Status.CLOSED) {
            throw error(CONFLICT, "The ticket is closed");
        }
        if (internal && !user.isStaff()) {
            throw error(FORBIDDEN, "Only staff can write internal notes");
        }
        Instant now = now();
        insertComment(id, user, body, internal, now);
        if (internal) {
            // leaves the ticket, and its version, exactly as the requester last saw it
            return get(user, id);
        }
        boolean ownTicket = t.requesterId() == user.id();
        boolean answersRequester = user.isStaff() && !ownTicket;
        Instant firstResponse = t.firstResponseAt() == null && answersRequester ? now : t.firstResponseAt();
        // the requester's reply restarts the clock
        Ticket.Status status = ownTicket && t.status() == Ticket.Status.WAITING
                ? Ticket.Status.IN_PROGRESS : t.status();
        move(t, status, t.assigneeId(), firstResponse, now);
        return get(user, id);
    }

    @Transactional
    TicketView assign(User user, long id, long assigneeId, int version) {
        requireStaff(user);
        Ticket t = locked(user, id, version);
        requireOpen(t);
        if (user.role() != User.Role.MANAGER && assigneeId != user.id()) {
            throw error(FORBIDDEN, "Agents can only take a ticket for themselves");
        }
        if (user.role() != User.Role.MANAGER && t.assigneeId() != null && t.assigneeId() != user.id()) {
            throw error(FORBIDDEN, "Only a manager can reassign a colleague's ticket");
        }
        if (!users.byId(assigneeId).map(User::isStaff).orElse(false)) {
            throw error(BAD_REQUEST, "Tickets can only be assigned to staff");
        }
        db.sql("update tickets set assignee_id = ?, version = version + 1 where id = ?")
                .params(assigneeId, id).update();
        return get(user, id);
    }

    @Transactional
    TicketView prioritize(User user, long id, Priority priority, int version) {
        if (user.role() != User.Role.MANAGER) {
            throw error(FORBIDDEN, "Only a manager can change the priority");
        }
        Ticket t = locked(user, id, version);
        requireOpen(t);
        if (priority == t.priority()) {
            return view(user, t);
        }
        Instant now = now();
        boolean responseMissed = t.responseMissed() || Sla.responseMissedNow(calendar, t, now);
        boolean resolutionMissed = t.resolutionMissed() || Sla.resolutionMissedNow(calendar, t, now);
        db.sql("""
                        update tickets set priority = ?, priority_set_at = ?, response_missed = ?,
                               resolution_missed = ?, version = version + 1
                        where id = ?""")
                .params(priority.name(), timestamp(now), responseMissed, resolutionMissed, id).update();
        return get(user, id);
    }

    static List<Action> allowed(User user, Ticket t) {
        boolean staff = user.isStaff();
        boolean owner = t.requesterId() == user.id();
        List<Action> actions = new ArrayList<>();
        switch (t.status()) {
            case NEW -> {
                if (staff) actions.add(Action.START);
            }
            case IN_PROGRESS -> {
                if (staff) actions.addAll(List.of(Action.WAIT, Action.RESOLVE));
            }
            case WAITING -> {
                if (staff) actions.addAll(List.of(Action.RESUME, Action.RESOLVE));
            }
            case RESOLVED -> {
                if (staff || owner) actions.add(Action.REOPEN);
                if (owner || user.role() == User.Role.MANAGER) actions.add(Action.CLOSE);
            }
            case CLOSED -> { }
        }
        return actions;
    }

    /** Applies a status change and keeps the paused time of the resolution clock. */
    private void move(Ticket t, Ticket.Status status, Long assignee, Instant firstResponse, Instant now) {
        long paused = t.pausedSeconds();
        Instant waitingSince = t.waitingSince();
        Instant resolvedAt = t.resolvedAt();
        if (t.status() == Ticket.Status.WAITING && status != Ticket.Status.WAITING) {
            paused += calendar.between(t.waitingSince(), now).toSeconds();
            waitingSince = null;
        }
        if (t.status() != Ticket.Status.WAITING && status == Ticket.Status.WAITING) {
            waitingSince = now;
        }
        if (t.status() == Ticket.Status.RESOLVED && status == Ticket.Status.IN_PROGRESS) {
            // time spent resolved is not counted against the team
            paused += calendar.between(t.resolvedAt(), now).toSeconds();
            resolvedAt = null;
        }
        if (status == Ticket.Status.RESOLVED && t.status() != Ticket.Status.RESOLVED) {
            resolvedAt = now;
        }
        db.sql("""
                        update tickets set status = ?, assignee_id = ?, first_response_at = ?, resolved_at = ?,
                               waiting_since = ?, paused_seconds = ?, version = version + 1
                        where id = ?""")
                .params(status.name(), assignee, timestamp(firstResponse), timestamp(resolvedAt),
                        timestamp(waitingSince), paused, t.id())
                .update();
    }

    private TicketView view(User user, Ticket t) {
        Instant now = now();
        return new TicketView(t, Sla.response(calendar, t, now), Sla.resolution(calendar, t, now),
                allowed(user, t));
    }

    /** A requester asking about someone else's ticket learns nothing, not even that it exists. */
    private Ticket visible(User user, long id, boolean lock) {
        return db.sql(SELECT + "where t.id = ?" + (lock ? " for update of t" : ""))
                .param(id).query(TicketService::map).optional()
                .filter(t -> user.isStaff() || t.requesterId() == user.id())
                .orElseThrow(() -> error(NOT_FOUND, "No such ticket"));
    }

    private Ticket locked(User user, long id, int version) {
        Ticket t = visible(user, id, true);
        if (t.version() != version) {
            throw error(CONFLICT, "Someone else changed this ticket. Reload and try again");
        }
        return t;
    }

    private void insertComment(long ticketId, User author, String body, boolean internal, Instant at) {
        db.sql("insert into comments (ticket_id, author_id, body, internal, created_at) values (?, ?, ?, ?, ?)")
                .params(ticketId, author.id(), body.strip(), internal, timestamp(at)).update();
    }

    private Instant now() {
        return clock.instant().truncatedTo(ChronoUnit.SECONDS);
    }

    private static void requireStaff(User user) {
        if (!user.isStaff()) {
            throw error(FORBIDDEN, "Staff only");
        }
    }

    private static void requireOpen(Ticket t) {
        if (t.status() == Ticket.Status.RESOLVED || t.status() == Ticket.Status.CLOSED) {
            throw error(CONFLICT, "The ticket is already resolved");
        }
    }

    private static ResponseStatusException error(HttpStatus status, String message) {
        return new ResponseStatusException(status, message);
    }

    private static Ticket map(ResultSet rs, int row) throws SQLException {
        return new Ticket(rs.getLong("id"), rs.getString("title"), rs.getString("description"),
                Priority.valueOf(rs.getString("priority")), Ticket.Status.valueOf(rs.getString("status")),
                rs.getLong("requester_id"), rs.getString("requester"),
                rs.getObject("assignee_id", Long.class), rs.getString("assignee"), rs.getInt("version"),
                instant(rs, "created_at"), instant(rs, "first_response_at"), instant(rs, "resolved_at"),
                instant(rs, "waiting_since"), rs.getLong("paused_seconds"),
                instant(rs, "priority_set_at"), rs.getBoolean("response_missed"),
                rs.getBoolean("resolution_missed"));
    }

    private static Instant instant(ResultSet rs, String column) throws SQLException {
        OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
        return value == null ? null : value.toInstant();
    }

    private static OffsetDateTime timestamp(Instant value) {
        return value == null ? null : value.atOffset(ZoneOffset.UTC);
    }
}
