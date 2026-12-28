package com.thiago.servicedesk;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Demo accounts with a public password, and a few tickets in different states. */
@Component
@ConditionalOnBooleanProperty("app.demo")
class DemoData implements ApplicationRunner {
    static final String PASSWORD = "demo-pass-1";

    private final Users users;
    private final PasswordEncoder encoder;
    private final JdbcClient db;
    private final BusinessCalendar calendar;
    private final Clock clock;

    DemoData(Users users, PasswordEncoder encoder, JdbcClient db, BusinessCalendar calendar, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.db = db;
        this.calendar = calendar;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.byUsername("ana").isPresent()) {
            return;
        }
        String hash = encoder.encode(PASSWORD);
        users.create("ana", "Ana (requester)", User.Role.REQUESTER, hash);
        users.create("bruno", "Bruno (requester)", User.Role.REQUESTER, hash);
        users.create("carla", "Carla (agent)", User.Role.AGENT, hash);
        users.create("diego", "Diego (agent)", User.Role.AGENT, hash);
        users.create("elena", "Elena (manager)", User.Role.MANAGER, hash);

        ticket("Cannot connect to the VPN from home", "It fails after the password prompt.",
                "P2", "NEW", "ana", null, 2);
        ticket("Invoice printer prints blank pages", "Second floor, since this morning.",
                "P3", "IN_PROGRESS", "bruno", "carla", 6);
        ticket("New laptop for the intern", "Starts on Monday.", "P4", "NEW", "ana", null, 1);
        ticket("Shared mailbox is full", "Customers get bounce messages.", "P2", "NEW", "bruno", null, 14);
        ticket("Payroll export has the wrong totals", "Totals differ from the bank file.",
                "P1", "IN_PROGRESS", "ana", "diego", 3);
    }

    private void ticket(String title, String description, String priority, String status,
                        String requester, String assignee, int workingHoursAgo) {
        Instant created = workingHoursBefore(clock.instant(), Duration.ofHours(workingHoursAgo));
        db.sql("""
                        insert into tickets (title, description, priority, status, requester_id, assignee_id,
                                             created_at, priority_set_at, first_response_at)
                        values (?, ?, ?, ?, (select id from users where username = ?),
                                (select id from users where username = ?), ?, ?, ?)""")
                .params(title, description, priority, status, requester, assignee,
                        created.atOffset(ZoneOffset.UTC), created.atOffset(ZoneOffset.UTC),
                        assignee == null ? null : calendar.add(created, Duration.ofMinutes(30)).atOffset(ZoneOffset.UTC))
                .update();
    }

    private Instant workingHoursBefore(Instant now, Duration amount) {
        Instant earliest = now.minus(Duration.ofDays(30));
        Duration target = calendar.between(earliest, now).minus(amount);
        return calendar.add(earliest, target);
    }
}
