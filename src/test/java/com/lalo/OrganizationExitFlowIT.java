package com.lalo;

import fixture.mail.Mailbox;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

class OrganizationExitFlowIT extends GroupFlow {
    @Test
    @DisplayName("F7 after F4 and F5 with real tokens")
    void flow(
            @LocalServerPort int port,
            @Autowired Mailbox mailbox,
            @Autowired org.testcontainers.postgresql.PostgreSQLContainer db)
            throws Exception {
        groups(port, mailbox, db);
    }
}
