package com.thiago.servicedesk;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.empty;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.jayway.jsonpath.JsonPath;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "app.demo=true")
@AutoConfigureMockMvc
@Import(ApiTest.Config.class)
class ApiTest {
    static class TestClock extends Clock {
        Instant now;

        @Override public Instant instant() { return now; }
        @Override public ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(ZoneId zone) { return this; }

        void set(String madrid) {
            now = LocalDateTime.parse(madrid).atZone(BusinessCalendar.ZONE).toInstant();
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Config {
        @Bean
        @ServiceConnection
        PostgreSQLContainer postgres() {
            return new PostgreSQLContainer("postgres:17-alpine");
        }

        @Bean
        @Primary
        TestClock testClock() {
            TestClock clock = new TestClock();
            clock.set("2027-02-01T09:00");
            return clock;
        }
    }

    @Autowired MockMvc mvc;
    @Autowired TestClock clock;
    @Autowired JdbcClient db;

    @BeforeEach
    void emptyTickets() {
        db.sql("truncate comments, tickets restart identity").update();
        clock.set("2027-02-01T09:00"); // a Monday
    }

    private ResultActions as(String who, String url) throws Exception {
        return mvc.perform(get(url).with(user(who)));
    }

    private ResultActions send(String who, String url, String json) throws Exception {
        return mvc.perform(post(url).with(user(who)).with(csrf())
                .contentType(MediaType.APPLICATION_JSON).content(json));
    }

    private int newTicket(String who, String priority) throws Exception {
        String body = send(who, "/api/tickets",
                "{\"title\":\"t\",\"description\":\"d\",\"priority\":\"%s\"}".formatted(priority))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
        return JsonPath.read(body, "$.ticket.id");
    }

    private ResultActions act(String who, int id, String action, int version, String comment) throws Exception {
        return send(who, "/api/tickets/" + id + "/actions",
                "{\"action\":\"%s\",\"version\":%d,\"comment\":\"%s\"}".formatted(action, version, comment));
    }

    private ResultActions comment(String who, int id, String body, boolean internal) throws Exception {
        return send(who, "/api/tickets/" + id + "/comments",
                "{\"body\":\"%s\",\"internal\":%s}".formatted(body, internal));
    }

    private ResultActions prioritize(String who, int id, String priority, int version) throws Exception {
        return send(who, "/api/tickets/" + id + "/priority",
                "{\"priority\":\"%s\",\"version\":%d}".formatted(priority, version));
    }

    private ResultActions assign(String who, int id, String assignee, int version) throws Exception {
        long assigneeId = db.sql("select id from users where username = ?").param(assignee).query(Long.class).single();
        return send(who, "/api/tickets/" + id + "/assignee",
                "{\"assigneeId\":%d,\"version\":%d}".formatted(assigneeId, version));
    }

    @Test
    void nobodyGetsInWithoutSigningIn() throws Exception {
        mvc.perform(get("/api/tickets")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/me")).andExpect(status().isUnauthorized());
    }

    @Test
    void signingInNeedsTheRightPasswordAndTheCsrfToken() throws Exception {
        mvc.perform(post("/api/login").param("username", "ana").param("password", DemoData.PASSWORD))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/api/login").with(csrf()).param("username", "ana").param("password", "wrong"))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/login").with(csrf()).param("username", "ana").param("password", DemoData.PASSWORD))
                .andExpect(status().isNoContent());
    }

    @Test
    void writesWithoutTheCsrfTokenAreRefused() throws Exception {
        mvc.perform(post("/api/tickets").with(user("ana")).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"t\",\"description\":\"d\",\"priority\":\"P3\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void aRequesterCannotSeeOrTouchAnotherRequestersTicket() throws Exception {
        int id = newTicket("ana", "P3");
        as("bruno", "/api/tickets").andExpect(jsonPath("$", empty()));
        as("bruno", "/api/tickets/" + id).andExpect(status().isNotFound());
        as("bruno", "/api/tickets/" + id + "/comments").andExpect(status().isNotFound());
        comment("bruno", id, "hi", false).andExpect(status().isNotFound());
        act("bruno", id, "CLOSE", 0, "").andExpect(status().isNotFound());
        as("ana", "/api/tickets").andExpect(jsonPath("$", hasSize(1)));
        as("carla", "/api/tickets/" + id).andExpect(status().isOk());
    }

    @Test
    void internalNotesAreHiddenFromTheRequester() throws Exception {
        int id = newTicket("ana", "P3");
        comment("carla", id, "probably the old driver", true).andExpect(status().isOk())
                // a note to colleagues is not a response to the requester
                .andExpect(jsonPath("$.ticket.firstResponseAt").isEmpty())
                .andExpect(jsonPath("$.ticket.version").value(0));
        as("ana", "/api/tickets/" + id + "/comments").andExpect(jsonPath("$", empty()));
        as("carla", "/api/tickets/" + id + "/comments").andExpect(jsonPath("$", hasSize(1)));
        comment("ana", id, "x", true).andExpect(status().isForbidden());
    }

    @Test
    void requestersCannotDeclareAnEmergencyOrSeeTheStaffList() throws Exception {
        int id = newTicket("ana", "P1");
        as("ana", "/api/tickets/" + id).andExpect(jsonPath("$.ticket.priority").value("P2"));
        as("ana", "/api/staff").andExpect(status().isForbidden());
        as("carla", "/api/staff").andExpect(jsonPath("$", hasSize(3)));
    }

    @Test
    void theLifecycleOnlyAllowsItsOwnSteps() throws Exception {
        int id = newTicket("ana", "P3");
        as("ana", "/api/tickets/" + id).andExpect(jsonPath("$.actions", empty()));
        act("ana", id, "START", 0, "").andExpect(status().isForbidden());
        act("carla", id, "CLOSE", 0, "").andExpect(status().isConflict());
        act("carla", id, "RESOLVE", 0, "done").andExpect(status().isConflict());
        act("carla", id, "START", 0, "").andExpect(jsonPath("$.ticket.assignee").value("Carla (agent)"));
        act("carla", id, "RESOLVE", 1, "  ").andExpect(status().isBadRequest());
        act("carla", id, "RESOLVE", 1, "Replaced the cable").andExpect(jsonPath("$.ticket.status").value("RESOLVED"));
        // only the owner or a manager confirms that it is over
        act("carla", id, "CLOSE", 2, "").andExpect(status().isConflict());
        as("ana", "/api/tickets/" + id).andExpect(jsonPath("$.actions", contains("REOPEN", "CLOSE")));
        act("ana", id, "CLOSE", 2, "").andExpect(jsonPath("$.ticket.status").value("CLOSED"));
        comment("ana", id, "one more thing", false).andExpect(status().isConflict());
        act("elena", id, "REOPEN", 3, "").andExpect(status().isConflict());
    }

    @Test
    void aChangeBasedOnAnOldVersionIsRefused() throws Exception {
        int id = newTicket("ana", "P3");
        act("carla", id, "START", 0, "").andExpect(status().isOk());
        act("diego", id, "RESOLVE", 0, "done").andExpect(status().isConflict());
        prioritize("elena", id, "P2", 0).andExpect(status().isConflict());
        assign("elena", id, "diego", 0).andExpect(status().isConflict());
    }

    @Test
    void assigningFollowsTheRoles() throws Exception {
        int id = newTicket("ana", "P3");
        assign("ana", id, "ana", 0).andExpect(status().isForbidden());
        assign("carla", id, "diego", 0).andExpect(status().isForbidden());
        assign("carla", id, "carla", 0).andExpect(status().isOk());
        assign("diego", id, "diego", 1).andExpect(status().isForbidden());
        assign("elena", id, "bruno", 1).andExpect(status().isBadRequest());
        assign("elena", id, "diego", 1).andExpect(jsonPath("$.ticket.assignee").value("Diego (agent)"));
    }

    @Test
    void theClockStopsWhileWaitingAndStartsAgainWhenTheRequesterReplies() throws Exception {
        int id = newTicket("ana", "P2"); // 9 working hours to resolve: due Monday 18:00
        act("carla", id, "START", 0, "").andExpect(status().isOk());
        clock.set("2027-02-01T11:00");
        act("carla", id, "WAIT", 1, "Which version?").andExpect(jsonPath("$.resolution.state").value("PAUSED"))
                .andExpect(jsonPath("$.response.state").value("MET"));
        clock.set("2027-02-03T11:00"); // two working days later
        comment("ana", id, "Version 4", false)
                .andExpect(jsonPath("$.ticket.status").value("IN_PROGRESS"))
                .andExpect(jsonPath("$.ticket.pausedSeconds").value(Duration.ofHours(18).toSeconds()))
                .andExpect(jsonPath("$.resolution.due").value("2027-02-03T17:00:00Z"));
    }

    @Test
    void anInternalNoteDoesNotRestartTheClock() throws Exception {
        int id = newTicket("ana", "P2");
        act("carla", id, "START", 0, "").andExpect(status().isOk());
        act("carla", id, "WAIT", 1, "Which version?").andExpect(status().isOk());
        comment("carla", id, "still waiting", true).andExpect(jsonPath("$.ticket.status").value("WAITING"));
        comment("carla", id, "ping", false).andExpect(jsonPath("$.ticket.status").value("WAITING"));
    }

    @Test
    void timeSpentResolvedIsNotCountedAfterReopening() throws Exception {
        int id = newTicket("ana", "P2");
        act("carla", id, "START", 0, "").andExpect(status().isOk());
        clock.set("2027-02-01T10:00");
        act("carla", id, "RESOLVE", 1, "Restarted it").andExpect(jsonPath("$.resolution.state").value("MET"));
        clock.set("2027-02-04T10:00");
        act("ana", id, "REOPEN", 2, "It is back").andExpect(jsonPath("$.resolution.state").value("OK"))
                .andExpect(jsonPath("$.ticket.resolvedAt").isEmpty())
                .andExpect(jsonPath("$.ticket.pausedSeconds").value(Duration.ofHours(27).toSeconds()));
    }

    @Test
    void targetsAreAtRiskAndThenBreached() throws Exception {
        newTicket("ana", "P2"); // respond within 4 hours, resolve within 9
        clock.set("2027-02-01T12:30");
        as("carla", "/api/tickets").andExpect(jsonPath("$[0].response.state").value("AT_RISK"))
                .andExpect(jsonPath("$[0].resolution.state").value("OK"));
        clock.set("2027-02-01T13:00");
        as("carla", "/api/tickets").andExpect(jsonPath("$[0].response.state").value("AT_RISK"));
        clock.set("2027-02-01T13:01");
        as("carla", "/api/tickets").andExpect(jsonPath("$[0].response.state").value("BREACHED"));
    }

    @Test
    void aMissedTargetStaysMissedWhateverThePriorityBecomes() throws Exception {
        int id = newTicket("ana", "P2"); // respond by 13:00
        prioritize("carla", id, "P4", 0).andExpect(status().isForbidden());
        clock.set("2027-02-01T14:00");
        prioritize("elena", id, "P4", 0).andExpect(jsonPath("$.response.state").value("BREACHED"))
                .andExpect(jsonPath("$.resolution.state").value("OK"));
    }

    @Test
    void escalatingFirstDoesNotLaunderAMissedTarget() throws Exception {
        int id = newTicket("ana", "P2");
        clock.set("2027-02-01T14:00");
        prioritize("elena", id, "P1", 0).andExpect(status().isOk());
        prioritize("elena", id, "P4", 1).andExpect(jsonPath("$.response.state").value("BREACHED"));
    }

    @Test
    void aMistakenEscalationCanBeUndone() throws Exception {
        int id = newTicket("ana", "P4");
        clock.set("2027-02-01T15:00");
        // as P1 it should have been answered at 10:00, before anyone called it P1
        prioritize("elena", id, "P1", 0).andExpect(jsonPath("$.response.state").value("BREACHED"));
        prioritize("elena", id, "P4", 1).andExpect(jsonPath("$.response.state").value("OK"))
                .andExpect(jsonPath("$.resolution.state").value("OK"));
    }

    @Test
    void twoSimultaneousChangesToOneVersionCannotBothWin() throws Exception {
        try (var pool = Executors.newFixedThreadPool(2)) {
            for (int round = 0; round < 30; round++) {
                int id = newTicket("ana", "P3");
                var gate = new CyclicBarrier(2);
                Callable<Integer> carla = () -> {
                    gate.await();
                    return act("carla", id, "START", 0, "").andReturn().getResponse().getStatus();
                };
                Callable<Integer> diego = () -> {
                    gate.await();
                    return act("diego", id, "START", 0, "").andReturn().getResponse().getStatus();
                };
                var results = new ArrayList<Integer>();
                for (var result : pool.invokeAll(List.of(carla, diego))) {
                    results.add(result.get());
                }
                assertEquals(List.of(200, 409), results.stream().sorted().toList(), "round " + round);
            }
        }
    }

    @Test
    void tooLongOrEmptyInputIsRefused() throws Exception {
        send("ana", "/api/tickets", "{\"title\":\"%s\",\"description\":\"d\",\"priority\":\"P3\"}"
                .formatted("x".repeat(121))).andExpect(status().isBadRequest());
        send("ana", "/api/tickets", "{\"title\":\" \",\"description\":\"d\",\"priority\":\"P3\"}")
                .andExpect(status().isBadRequest());
        send("ana", "/api/tickets", "{\"title\":\"t\",\"description\":\"d\",\"priority\":\"P9\"}")
                .andExpect(status().isBadRequest());
        send("ana", "/api/tickets", "{\"title\":\"a\\u0000b\",\"description\":\"d\",\"priority\":\"P3\"}")
                .andExpect(status().isBadRequest());
        int id = newTicket("ana", "P3");
        comment("ana", id, "a\\u0000b", false).andExpect(status().isBadRequest());
        act("carla", id, "START", 0, "a\\u0000b").andExpect(status().isBadRequest());
    }
}
