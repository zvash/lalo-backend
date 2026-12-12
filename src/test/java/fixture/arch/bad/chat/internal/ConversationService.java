package fixture.arch.bad.chat.internal;

import org.springframework.security.access.AccessDeniedException;

class ConversationService {
    void read() {
        throw new AccessDeniedException("Hidden conversation");
    }
}
