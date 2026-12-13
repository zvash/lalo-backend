package com.lalo.organizations.internal.store;

import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.UserId;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@NotTenantScoped(reason = "Profiles belong to users across organizations.")
public class UserProfileRepository {
    private final JdbcClient jdbc;

    UserProfileRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public boolean insert(UserId id, String email, String name, String zone, String locale) {
        return jdbc.sql("""
                    insert into org.user_profile (user_id,email,full_name,display_name,time_zone,locale)
                    values (?, ?, ?, ?, ?, ?)
                    on conflict on constraint user_profile_email_key do nothing
                    """).params(id.value(), email, name, name, zone, locale).update() == 1;
    }
}
