package fixture.security;

import com.lalo.identity.CurrentUser;
import com.lalo.shared.UserPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class WhoAmIController {
    @GetMapping("/v1/probe/whoami")
    String who(CurrentUser user, UserPrincipal principal) {
        if (!principal.userId().equals(user.userId())) throw new IllegalStateException();
        return principal.getName();
    }
}
