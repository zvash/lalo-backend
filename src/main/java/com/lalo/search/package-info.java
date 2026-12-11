@org.springframework.modulith.ApplicationModule(
        displayName = "Search",
        allowedDependencies = {
            "identity",
            "organizations",
            "organizations :: events",
            "chat",
            "chat :: events",
            "shared"
        })
package com.lalo.search;
