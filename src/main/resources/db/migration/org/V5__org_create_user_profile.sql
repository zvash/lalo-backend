-- TRD 7.2. One profile per Lalo user (USR-01). Organizations creates it in the provisioning transaction.
CREATE TABLE org.user_profile
(
    user_id          UUID          CONSTRAINT user_profile_user_id_nn          NOT NULL,
    email            public.citext CONSTRAINT user_profile_email_nn            NOT NULL,
    email_version    BIGINT        CONSTRAINT user_profile_email_version_nn    NOT NULL DEFAULT 0,
    full_name        TEXT          CONSTRAINT user_profile_full_name_nn        NOT NULL,
    display_name     TEXT          CONSTRAINT user_profile_display_name_nn     NOT NULL,
    time_zone        TEXT          CONSTRAINT user_profile_time_zone_nn        NOT NULL,
    locale           TEXT          CONSTRAINT user_profile_locale_nn           NOT NULL,
    status           TEXT          CONSTRAINT user_profile_status_nn           NOT NULL DEFAULT 'ACTIVE',
    created_at       TIMESTAMPTZ   CONSTRAINT user_profile_created_at_nn       NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   CONSTRAINT user_profile_updated_at_nn       NOT NULL DEFAULT now(),
    CONSTRAINT user_profile_pkey PRIMARY KEY (user_id),
    CONSTRAINT user_profile_email_key UNIQUE (email),
    CONSTRAINT user_profile_status_check CHECK (status IN ('ACTIVE', 'DISABLED', 'DELETED')),
    CONSTRAINT user_profile_full_name_check CHECK (char_length(full_name) BETWEEN 1 AND 100),
    CONSTRAINT user_profile_display_name_check CHECK (char_length(display_name) BETWEEN 1 AND 100),
    CONSTRAINT user_profile_time_zone_check CHECK (char_length(time_zone) BETWEEN 1 AND 64),
    CONSTRAINT user_profile_locale_check CHECK (char_length(locale) BETWEEN 2 AND 35),
    CONSTRAINT user_profile_email_version_check CHECK (email_version >= 0)
);

GRANT SELECT, INSERT, UPDATE ON org.user_profile TO lalo_app;

COMMENT ON TABLE org.user_profile IS 'Stores one profile per Lalo user across all organizations.';
COMMENT ON COLUMN org.user_profile.user_id IS 'Lalo user ID (UUIDv7) assigned by Identity.';
COMMENT ON COLUMN org.user_profile.email IS 'Verified email last applied to this profile.';
COMMENT ON COLUMN org.user_profile.email_version IS 'Latest email version applied from Identity.';
COMMENT ON COLUMN org.user_profile.full_name IS 'Full name of the user.';
COMMENT ON COLUMN org.user_profile.display_name IS 'Name shown to other users.';
COMMENT ON COLUMN org.user_profile.time_zone IS 'Preferred time zone for displaying dates and times.';
COMMENT ON COLUMN org.user_profile.locale IS 'Preferred language and regional settings.';
COMMENT ON COLUMN org.user_profile.status IS 'Current profile state, including soft deletion.';
COMMENT ON COLUMN org.user_profile.created_at IS 'Time when the profile was created.';
COMMENT ON COLUMN org.user_profile.updated_at IS 'Time when the profile was created or last changed.';

COMMENT ON CONSTRAINT user_profile_user_id_nn ON org.user_profile IS 'Every profile belongs to a user.';
COMMENT ON CONSTRAINT user_profile_email_nn ON org.user_profile IS 'Every profile has a verified email.';
COMMENT ON CONSTRAINT user_profile_email_version_nn ON org.user_profile IS 'Every profile tracks email changes.';
COMMENT ON CONSTRAINT user_profile_full_name_nn ON org.user_profile IS 'Every profile has a full name.';
COMMENT ON CONSTRAINT user_profile_display_name_nn ON org.user_profile IS 'Every profile has a name to show.';
COMMENT ON CONSTRAINT user_profile_time_zone_nn ON org.user_profile IS 'Every profile has a time zone.';
COMMENT ON CONSTRAINT user_profile_locale_nn ON org.user_profile IS 'Every profile has a locale.';
COMMENT ON CONSTRAINT user_profile_status_nn ON org.user_profile IS 'Every profile has a known state.';
COMMENT ON CONSTRAINT user_profile_created_at_nn ON org.user_profile IS 'Every profile records its creation time.';
COMMENT ON CONSTRAINT user_profile_updated_at_nn ON org.user_profile IS 'Every profile records its last change.';
COMMENT ON CONSTRAINT user_profile_pkey ON org.user_profile IS 'Prevents multiple profiles for one user.';
COMMENT ON CONSTRAINT user_profile_email_key ON org.user_profile IS
    'Prevents two profiles from sharing an email, even when the case differs.';
COMMENT ON CONSTRAINT user_profile_status_check ON org.user_profile IS 'Allows only ACTIVE, DISABLED and DELETED.';
COMMENT ON CONSTRAINT user_profile_full_name_check ON org.user_profile IS 'Limits full names to 1–100 code points.';
COMMENT ON CONSTRAINT user_profile_display_name_check ON org.user_profile IS 'Limits display names to 1–100 code points.';
COMMENT ON CONSTRAINT user_profile_time_zone_check ON org.user_profile IS 'Limits time zone IDs to 1–64 characters.';
COMMENT ON CONSTRAINT user_profile_locale_check ON org.user_profile IS 'Limits locale tags to 2–35 characters.';
COMMENT ON CONSTRAINT user_profile_email_version_check ON org.user_profile IS 'Prevents negative email versions.';

COMMENT ON INDEX org.user_profile_pkey IS 'Finds a profile by Lalo user ID.';
COMMENT ON INDEX org.user_profile_email_key IS 'Finds a profile by email without regard to case.';
