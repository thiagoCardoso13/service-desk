package com.thiago.servicedesk;

import java.time.Instant;

public record Ticket(long id, String title, String description, Priority priority, Status status,
                     long requesterId, String requester, Long assigneeId, String assignee, int version,
                     Instant createdAt, Instant firstResponseAt, Instant resolvedAt, Instant waitingSince,
                     long pausedSeconds, Instant prioritySetAt, boolean responseMissed,
                     boolean resolutionMissed) {
    public enum Status { NEW, IN_PROGRESS, WAITING, RESOLVED, CLOSED }
}
