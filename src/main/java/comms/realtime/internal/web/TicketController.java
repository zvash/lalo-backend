package comms.realtime.internal.web;

import comms.identity.CurrentUser;
import comms.realtime.internal.ticket.TicketStore;
import comms.realtime.internal.ticket.Tickets;
import comms.shared.NotIdempotent;
import comms.shared.RateLimited;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
class TicketController {
    private final TicketStore store;

    TicketController(TicketStore store) {
        this.store = store;
    }

    @ApiResponse(responseCode = "200", description = "Success.", useReturnTypeSchema = true)
    @RateLimited("realtime-ticket")
    @NotIdempotent(reason = "A ticket works once and is never replayed (TRD 9.1, 10.1).")
    @Operation(operationId = "issueRealtimeTicket")
    @PostMapping(path = "/v1/realtime/tickets", produces = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<TicketResponse> issue(CurrentUser user) {
        var ticket = Tickets.next();
        var expiresAt = store.issue(user.userId(), ticket);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).body(new TicketResponse(ticket, expiresAt));
    }
}
