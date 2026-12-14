package com.lalo.organizations;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lalo.PostgresTestConfiguration;
import com.lalo.identity.events.AccountProvisioned;
import com.lalo.shared.ApiException;
import com.lalo.shared.UserId;
import com.lalo.shared.UuidV7;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.test.ApplicationModuleTest;
import org.springframework.modulith.test.Scenario;

@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import(PostgresTestConfiguration.class)
class OrganizationsModuleIT {
    @org.springframework.test.context.bean.override.mockito.MockitoBean
    org.springframework.security.oauth2.jwt.JwtDecoder decoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    UuidV7 ids;

    @Test
    void createsProfileAndRollsBackDuplicate(Scenario scenario) {
        var email = UUID.randomUUID() + "@profile.test";
        var event = new AccountProvisioned(new UserId(ids.generateId()), email, "First User", null);
        scenario.publish(event)
                .andWaitForStateChange(
                        () -> jdbc.sql(
                                        "select full_name,display_name,time_zone,locale from org.user_profile where user_id=?")
                                .param(event.userId().value())
                                .query()
                                .listOfRows(),
                        rows -> !rows.isEmpty())
                .andVerify(rows ->
                        assertThat(rows.getFirst().values()).containsExactly("First User", "First User", "UTC", "en"));
        var duplicate = new AccountProvisioned(new UserId(ids.generateId()), email, "Other User", null);
        assertThatThrownBy(() -> scenario.publish(duplicate).andWaitForStateChange(() -> true))
                .isInstanceOf(ApiException.class)
                .hasMessage("PROFILE_EMAIL_CONFLICT");
        assertThat(jdbc.sql("select user_id from org.user_profile where email=?")
                        .param(email)
                        .query(UUID.class)
                        .list())
                .containsExactly(event.userId().value());
    }
}
