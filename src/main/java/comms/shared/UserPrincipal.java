package comms.shared;

import java.security.Principal;

public interface UserPrincipal extends Principal {
    UserId userId();
}
