package com.lalo.shared;

import java.security.Principal;

public interface UserPrincipal extends Principal {
    UserId userId();
}
