ALTER TABLE user_profiles
    ADD COLUMN cover_version uuid,
    ADD COLUMN cover_data bytea CHECK (octet_length(cover_data) BETWEEN 1 AND 1048576),
    ADD CONSTRAINT user_profiles_cover_complete CHECK ((cover_version IS NULL) = (cover_data IS NULL));
