package com.thiago.servicedesk;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.security.Principal;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
class ApiController {
    /** PostgreSQL cannot store the NUL character; refuse it here instead of failing on insert. */
    private static final String NO_NUL = "[^\\x00]*";

    record NewTicket(@NotBlank @Size(max = 120) @Pattern(regexp = NO_NUL) String title, @NotBlank @Size(max = 4000) @Pattern(regexp = NO_NUL) String description,
                     @NotNull Priority priority) {}

    record ActionRequest(@NotNull TicketService.Action action, @NotNull Integer version,
                         @Size(max = 4000) @Pattern(regexp = NO_NUL) String comment) {}

    record NewComment(@NotBlank @Size(max = 4000) @Pattern(regexp = NO_NUL) String body, boolean internal) {}

    record Assignment(@NotNull Long assigneeId, @NotNull Integer version) {}

    record PriorityChange(@NotNull Priority priority, @NotNull Integer version) {}

    private final TicketService tickets;
    private final Users users;

    ApiController(TicketService tickets, Users users) {
        this.tickets = tickets;
        this.users = users;
    }

    @GetMapping("/me")
    User me(Principal principal) {
        return users.byUsername(principal.getName())
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED));
    }

    @GetMapping("/staff")
    List<User> staff(Principal principal) {
        if (!me(principal).isStaff()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Staff only");
        }
        return users.staff();
    }

    @GetMapping("/tickets")
    List<TicketService.TicketView> list(Principal principal) {
        return tickets.list(me(principal));
    }

    @PostMapping("/tickets")
    @ResponseStatus(HttpStatus.CREATED)
    TicketService.TicketView create(Principal principal, @Valid @RequestBody NewTicket body) {
        return tickets.create(me(principal), body.title().strip(), body.description().strip(), body.priority());
    }

    @GetMapping("/tickets/{id}")
    TicketService.TicketView get(Principal principal, @PathVariable long id) {
        return tickets.get(me(principal), id);
    }

    @GetMapping("/tickets/{id}/comments")
    List<TicketService.Comment> comments(Principal principal, @PathVariable long id) {
        return tickets.comments(me(principal), id);
    }

    @PostMapping("/tickets/{id}/comments")
    TicketService.TicketView comment(Principal principal, @PathVariable long id,
                                     @Valid @RequestBody NewComment body) {
        return tickets.comment(me(principal), id, body.body(), body.internal());
    }

    @PostMapping("/tickets/{id}/actions")
    TicketService.TicketView act(Principal principal, @PathVariable long id,
                                 @Valid @RequestBody ActionRequest body) {
        return tickets.act(me(principal), id, body.action(), body.version(), body.comment());
    }

    @PostMapping("/tickets/{id}/assignee")
    TicketService.TicketView assign(Principal principal, @PathVariable long id,
                                    @Valid @RequestBody Assignment body) {
        return tickets.assign(me(principal), id, body.assigneeId(), body.version());
    }

    @PostMapping("/tickets/{id}/priority")
    TicketService.TicketView prioritize(Principal principal, @PathVariable long id,
                                        @Valid @RequestBody PriorityChange body) {
        return tickets.prioritize(me(principal), id, body.priority(), body.version());
    }
}
