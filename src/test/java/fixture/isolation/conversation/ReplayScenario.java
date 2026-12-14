package fixture.isolation.conversation;

import fixture.isolation.IsolationClient.Reply;
import java.util.function.Supplier;

public record ReplayScenario(String name, Supplier<Reply> request, Runnable revoke, String expectedCode) {}
