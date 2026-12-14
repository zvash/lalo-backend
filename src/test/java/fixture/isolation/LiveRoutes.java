package fixture.isolation;

import java.util.*;
import org.springframework.web.context.WebApplicationContext;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

public final class LiveRoutes {
    public static List<String> findings(WebApplicationContext context, ApiDocument doc, String prefix) {
        var issues = new ArrayList<String>();
        var keys = new TreeSet<String>();
        context.getBeansOfType(RequestMappingHandlerMapping.class)
                .values()
                .forEach(mapping -> mapping.getHandlerMethods().forEach((info, handler) -> {
                    if (!handler.getBeanType().getName().startsWith(prefix)) return;
                    for (String path : info.getPatternValues())
                        if (path.startsWith("/v1/") || path.equals("/v1")) {
                            var methods = info.getMethodsCondition().getMethods();
                            if (methods.isEmpty()) issues.add("Unconstrained " + path);
                            for (var method : methods)
                                if (!keys.add(method + " " + path)) issues.add("Ambiguous " + path);
                        }
                }));
        for (String key : keys) if (!doc.keys().contains(key)) issues.add("Undocumented " + key);
        for (String key : doc.keys()) if (!keys.contains(key)) issues.add("Unmapped " + key);
        for (String name : context.getBeanNamesForType(RouterFunction.class)) issues.add("Functional route " + name);
        return issues;
    }
}
