package fixture.security;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class TokenProbeController {
    @GetMapping("/v1/probe/token")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void token() {}
}
