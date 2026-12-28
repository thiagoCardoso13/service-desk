package com.thiago.servicedesk;

import java.time.Duration;
import java.time.Instant;

/** State of one service-level target. {@code due} is null while the clock is stopped. */
public record Sla(State state, Instant due) {
    public enum State { OK, AT_RISK, PAUSED, MET, BREACHED }

    static Sla response(BusinessCalendar calendar, Ticket t, Instant now) {
        Duration target = t.priority().response;
        Instant due = calendar.add(t.createdAt(), target);
        if (t.responseMissed()) {
            return new Sla(State.BREACHED, null);
        }
        if (t.firstResponseAt() != null) {
            return new Sla(t.firstResponseAt().isAfter(due) ? State.BREACHED : State.MET, null);
        }
        return running(calendar, t.createdAt(), now, target, target, due);
    }

    static Sla resolution(BusinessCalendar calendar, Ticket t, Instant now) {
        Duration target = t.priority().resolution;
        Duration allowed = target.plusSeconds(t.pausedSeconds());
        Instant due = calendar.add(t.createdAt(), allowed);
        if (t.resolutionMissed()) {
            return new Sla(State.BREACHED, null);
        }
        if (t.resolvedAt() != null) {
            return new Sla(t.resolvedAt().isAfter(due) ? State.BREACHED : State.MET, null);
        }
        if (t.waitingSince() != null) {
            return new Sla(t.waitingSince().isAfter(due) ? State.BREACHED : State.PAUSED, null);
        }
        return running(calendar, t.createdAt(), now, target, allowed, due);
    }

    /**
     * Whether the deadline passed, unmet, while the current priority was in force. A deadline that
     * was already in the past when the priority was set does not count, so a mistaken escalation can
     * be undone.
     */
    static boolean responseMissedNow(BusinessCalendar calendar, Ticket t, Instant now) {
        Instant due = calendar.add(t.createdAt(), t.priority().response);
        Instant end = t.firstResponseAt() != null ? t.firstResponseAt() : now;
        return end.isAfter(due) && !due.isBefore(t.prioritySetAt());
    }

    static boolean resolutionMissedNow(BusinessCalendar calendar, Ticket t, Instant now) {
        Instant due = calendar.add(t.createdAt(), t.priority().resolution.plusSeconds(t.pausedSeconds()));
        Instant end = t.resolvedAt() != null ? t.resolvedAt()
                : t.waitingSince() != null ? t.waitingSince() : now;
        return end.isAfter(due) && !due.isBefore(t.prioritySetAt());
    }

    /** At risk once less than a quarter of the target is left. */
    private static Sla running(BusinessCalendar calendar, Instant start, Instant now,
                               Duration target, Duration allowed, Instant due) {
        if (now.isAfter(due)) {
            return new Sla(State.BREACHED, due);
        }
        Duration left = allowed.minus(calendar.between(start, now));
        return new Sla(left.compareTo(target.dividedBy(4)) < 0 ? State.AT_RISK : State.OK, due);
    }
}
