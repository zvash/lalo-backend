package comms.organizations.internal;

import jakarta.validation.constraints.Min;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties("comms.organizations")
public record OrganizationLimits(
        @DefaultValue("10000") @Min(1) int maxMembers,
        @DefaultValue("50") @Min(1) int maxWorkspaces,
        @DefaultValue("500") @Min(1) int maxInvitationsPerDay) {}
