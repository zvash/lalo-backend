package com.lalo.realtime.internal.ticket;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashSet;
import org.junit.jupiter.api.Test;

class TicketsTests {
    @Test
    void generatesUniqueCanonicalTickets() {
        var seen = new HashSet<String>();
        for (int i = 0; i < 10_000; i++) {
            var ticket = Tickets.next();
            assertTrue(ticket.matches("[A-Za-z0-9_-]{43}"), "ticket alphabet and length");
            assertTrue(Tickets.wellFormed(ticket), "canonical ticket");
            assertTrue(seen.add(ticket), "unique ticket");
        }
    }

    @Test
    void rejectsMalformedAndNonCanonicalTickets() {
        assertFalse(Tickets.wellFormed(null));
        assertFalse(Tickets.wellFormed("A".repeat(42)));
        assertFalse(Tickets.wellFormed("A".repeat(42) + "+"));
        assertFalse(Tickets.wellFormed("A".repeat(43) + "="));
        assertFalse(Tickets.wellFormed("A".repeat(42) + "B"));
    }
}
