CREATE TABLE user_profiles (
    user_id bigint PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    phone text CHECK (phone ~ '^(3[0-9]{9}|[+][1-9][0-9]{6,14})$'),
    birth_date date,
    avatar_version uuid,
    avatar_data bytea CHECK (octet_length(avatar_data) BETWEEN 1 AND 1048576),
    CHECK ((avatar_version IS NULL) = (avatar_data IS NULL))
);
