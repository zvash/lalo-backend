package com.lalo;

import fixture.mail.Mailbox;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

class GroupFlowIT extends GroupFlow {
    @Test
    @DisplayName("F4 and F5 on five sockets")
    void flow(@LocalServerPort int port, @Autowired Mailbox mailbox) throws Exception {
        groups(port, mailbox, null);
    }
}
