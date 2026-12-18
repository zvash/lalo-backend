package com.lalo.chat.internal.group;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

/** GRP-03, PRD Q10. Platform Operators change it. Lowering it removes nobody (TRD 6.4). */
@Validated
@ConfigurationProperties("lalo.chat.groups")
public record GroupLimits(@DefaultValue("100") @Min(2) int maxMembers) {}
