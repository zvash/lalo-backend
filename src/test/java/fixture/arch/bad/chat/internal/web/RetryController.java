package fixture.arch.bad.chat.internal.web;

import com.lalo.shared.Idempotent;
import com.lalo.shared.NotIdempotent;
import com.lalo.shared.ReplayAccess;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;

@RestController
abstract class RetryController {
    @Retention(RetentionPolicy.RUNTIME)
    @RequestMapping(method = RequestMethod.POST, path = "/missing")
    @interface Create {}

    @Create
    abstract void missing();

    @Idempotent(replayAccess = ReplayAccess.class)
    @NotIdempotent(reason = "Conflicting policy")
    @PostMapping("/both")
    abstract void both();

    @NotIdempotent(reason = "  ")
    @RequestMapping(
            method = {RequestMethod.POST, RequestMethod.PUT},
            path = "/blank")
    abstract void blank();
}
