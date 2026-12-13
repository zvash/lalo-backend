package com.lalo.organizations.internal.store;

import com.lalo.organizations.internal.profile.ProfileChanges;
import com.lalo.organizations.internal.profile.UserProfile;
import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.UserId;
import java.util.Optional;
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

    public boolean applyEmail(UserId id, String email, long version) {
        return jdbc.sql("""
                update org.user_profile
                set email = ?, email_version = ?, updated_at = now()
                where user_id = ? and email_version < ?
                """).params(email, version, id.value(), version).update() == 1;
    }

    public boolean exists(UserId id) {
        return jdbc.sql("select exists(select 1 from org.user_profile where user_id = ?)")
                .param(id.value())
                .query(Boolean.class)
                .single();
    }

    public UserProfile require(UserId id) {
        return jdbc.sql("""
            select user_id, email, full_name, display_name, time_zone, locale
            from org.user_profile where user_id = ?
            """).param(id.value()).query(UserProfile.class).single();
    }

    public Optional<UserProfile> update(UserId id, ProfileChanges changes) {
        return jdbc.sql("""
            update org.user_profile
            set full_name = coalesce(:fullName, full_name),
                display_name = coalesce(:displayName, display_name),
                time_zone = coalesce(:timeZone, time_zone),
                locale = coalesce(:locale, locale),
                updated_at = now()
            where user_id = :id
              and (full_name, display_name, time_zone, locale) is distinct from
                  (coalesce(:fullName, full_name), coalesce(:displayName, display_name),
                   coalesce(:timeZone, time_zone), coalesce(:locale, locale))
            returning user_id, email, full_name, display_name, time_zone, locale
            """)
                .param("id", id.value())
                .param("fullName", changes.fullName())
                .param("displayName", changes.displayName())
                .param("timeZone", changes.timeZone())
                .param("locale", changes.locale())
                .query(UserProfile.class)
                .optional();
    }
}
