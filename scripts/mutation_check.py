#!/usr/bin/env python3
"""Removes one rule at a time and checks that some test fails. Needs Docker. Edits sources in place."""
import pathlib
import subprocess
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SERVER = ROOT / "server"
WEB = ROOT / "web"
JAVA = "server/src/main/java/com/thiago/servicedesk/"
SERVICE = JAVA + "TicketService.java"
SLA = JAVA + "Sla.java"
CALENDAR = JAVA + "BusinessCalendar.java"
SECURITY = JAVA + "SecurityConfig.java"
DETAIL = "web/src/app/ticket-detail.ts"

# (rule, file, code, replacement)
MUTATIONS = [
    ("requesters see only their own tickets", SERVICE,
     ".filter(t -> user.isStaff() || t.requesterId() == user.id())", ""),
    ("the list is filtered for requesters", SERVICE,
     "var query = user.isStaff()", "var query = true"),
    ("internal notes are hidden", SERVICE, 'user.isStaff() ? "" : "and not c.internal "', '""'),
    ("only staff write internal notes", SERVICE, "if (internal && !user.isStaff()) {", "if (false) {"),
    ("requesters cannot raise a P1", SERVICE,
     "!user.isStaff() && priority == Priority.P1 ? Priority.P2 : priority", "priority"),
    ("actions must be allowed", SERVICE, "if (!allowed(user, t).contains(action)) {", "if (false) {"),
    ("waiting and resolving need a comment", SERVICE,
     "if (needsComment && (comment == null || comment.isBlank())) {", "if (false) {"),
    ("closed tickets take no comments", SERVICE, "if (t.status() == Ticket.Status.CLOSED) {", "if (false) {"),
    ("stale versions are refused", SERVICE, "if (t.version() != version) {", "if (false) {"),
    ("changes lock the row", SERVICE, '(lock ? " for update of t" : "")', '""'),
    ("agents assign only themselves", SERVICE,
     "if (user.role() != User.Role.MANAGER && assigneeId != user.id()) {", "if (false) {"),
    ("agents cannot take a colleague's ticket", SERVICE,
     "if (user.role() != User.Role.MANAGER && t.assigneeId() != null && t.assigneeId() != user.id()) {",
     "if (false) {"),
    ("only staff are assignees", SERVICE,
     "if (!users.byId(assigneeId).map(User::isStaff).orElse(false)) {", "if (false) {"),
    ("only managers reprioritise", SERVICE, "if (user.role() != User.Role.MANAGER) {", "if (false) {"),
    ("a missed target is recorded before reprioritising", SERVICE,
     "boolean responseMissed = t.responseMissed() || Sla.responseMissedNow(calendar, t, now);",
     "boolean responseMissed = false;"),
    ("a mistaken escalation can be undone", SLA,
     "return end.isAfter(due) && !due.isBefore(t.prioritySetAt());\n    }\n\n    static",
     "return end.isAfter(due);\n    }\n\n    static"),
    ("the requester's reply restarts the clock", SERVICE,
     "ownTicket && t.status() == Ticket.Status.WAITING", "false"),
    ("waiting time is paused", SERVICE,
     "paused += calendar.between(t.waitingSince(), now).toSeconds();", ""),
    ("resolved time is not counted", SERVICE,
     "paused += calendar.between(t.resolvedAt(), now).toSeconds();", ""),
    ("weekends do not count", CALENDAR, "&& day.getDayOfWeek() != DayOfWeek.SUNDAY", ""),
    ("Good Friday does not count", CALENDAR,
     "&& !day.equals(easterSunday(day.getYear()).minusDays(2))", ""),
    ("the API needs a session", SECURITY, '.requestMatchers("/api/**").authenticated()', ""),
    ("writes need the CSRF token", SECURITY, ".csrf(CsrfConfigurer::spa)", ".csrf(csrf -> csrf.disable())"),
    ("an internal draft is never published by an action", DETAIL,
     "if (body && this.form.controls.internal.value) {", "if (false) {"),
]


def passes(file):
    if file.startswith("web/"):
        command, where = ["npx", "ng", "test", "--watch=false"], WEB
    else:
        command, where = ["./mvnw", "-q", "-B", "test"], SERVER
    return subprocess.run(command, cwd=where, capture_output=True).returncode == 0


def main():
    missed = 0
    for rule, file, code, replacement in MUTATIONS:
        path = ROOT / file
        original = path.read_text()
        if original.count(code) != 1:
            sys.exit(f"mutation out of date: {rule}")
        try:
            path.write_text(original.replace(code, replacement))
            survived = passes(file)
        finally:
            path.write_text(original)
        missed += survived
        print(f"{'MISSED ' if survived else 'noticed'}  {rule}", flush=True)
    print(f"{len(MUTATIONS) - missed}/{len(MUTATIONS)} removed rules noticed")
    sys.exit(1 if missed else 0)


if __name__ == "__main__":
    main()
