@org.springframework.modulith.ApplicationModule(
        displayName = "Realtime",
        allowedDependencies = {
            "identity",
            "identity :: events",
            "organizations",
            "organizations :: events",
            "chat :: events",
            "shared"
        })
package com.lalo.realtime;
