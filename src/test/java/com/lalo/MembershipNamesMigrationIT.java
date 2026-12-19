package com.lalo;

import static org.assertj.core.api.Assertions.*;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

class MembershipNamesMigrationIT {
    void migrate(String url, int version) {
        Flyway.configure()
                .dataSource(url, "lalo_owner", "local-owner")
                .defaultSchema("platform")
                .locations("classpath:db/migration")
                .target(Integer.toString(version))
                .load()
                .migrate();
    }

    @Test
    void upgrades() {
        try (var db = PostgresTestConfiguration.container().withReuse(false)) {
            db.start();
            var url = db.getJdbcUrl();
            migrate(url, 14);
            var jdbc = JdbcClient.create(new DriverManagerDataSource(url, "lalo_owner", "local-owner"));
            jdbc.sql(
                            "insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale) select uuidv7(),n||'@example.test','Name','Name','UTC','en' from generate_series(1,5) n")
                    .update();
            jdbc.sql(
                            "insert into org.organization(id,slug,name,created_by) select uuidv7(),'org-'||n,'Test',(select user_id from org.user_profile limit 1) from generate_series(1,2) n")
                    .update();
            jdbc.sql("""
insert into org.membership(org_id,user_id,role,status,joined_at,ended_at,ended_by)
select o.id,p.user_id,'MEMBER',case left(p.email::text,1) when '1' then 'ACTIVE' when '2' then 'LEFT' else 'REMOVED' end,
now()-left(p.email::text,1)::int*interval '1 day',case when left(p.email::text,1)<>'1' then now() end,
case when left(p.email::text,1)='2' then p.user_id end from org.organization o cross join org.user_profile p where left(p.email::text,1)<='3'
""").update();
            migrate(url, 15);
            assertThat(jdbc.sql(
                                    "select username::text from org.membership where nickname is null order by org_id,joined_at")
                            .query(String.class)
                            .list())
                    .containsExactly("member-1", "member-2", "member-3", "member-1", "member-2", "member-3");
            assertThat(jdbc.sql("select conname from pg_constraint where conrelid='org.membership'::regclass")
                            .query(String.class)
                            .list())
                    .contains(
                            "membership_username_check", "membership_nickname_check", "membership_org_id_username_key");
            jdbc.sql("update org.membership set username='taken' where username='member-2'")
                    .update();
            String insert =
                    "insert into org.membership(org_id,user_id,role) select id,user_id,'MEMBER' from org.organization cross join org.user_profile where email=?::public.citext";
            jdbc.sql(insert).param("4@example.test").update();
            migrate(url, 16);
            assertThat(jdbc.sql(
                                    "select username::text from org.membership join org.user_profile using(user_id) where email='4@example.test'")
                            .query(String.class)
                            .list())
                    .containsExactly("member-2", "member-2");
            assertThatThrownBy(() -> jdbc.sql(insert).param("5@example.test").update())
                    .rootCause()
                    .isInstanceOfSatisfying(PSQLException.class, e -> {
                        assertThat(e.getSQLState()).isEqualTo("23502");
                        assertThat(e.getServerErrorMessage().getColumn()).isEqualTo("username");
                    });
            assertThat(jdbc.sql("select conname from pg_constraint where conrelid='org.membership'::regclass")
                            .query(String.class)
                            .list())
                    .contains("membership_username_nn");
            SchemaCommentsIT.checkComments(jdbc);
        }
    }
}
