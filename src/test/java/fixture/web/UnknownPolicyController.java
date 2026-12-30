package fixture.web;

import comms.shared.RateLimited;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class UnknownPolicyController {
    @RateLimited("unknown")
    @GetMapping("/unknown")
    void unknown() {}
}
