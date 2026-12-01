CREATE TABLE workshop_profiles (
    owner_id bigint PRIMARY KEY REFERENCES users (id) ON DELETE CASCADE,
    phone text CHECK (phone ~ '^(3[0-9]{9}|[+][1-9][0-9]{6,14})$'),
    about text CHECK (char_length(about) BETWEEN 1 AND 1200),
    address text CHECK (char_length(address) BETWEEN 1 AND 240),
    show_avatar boolean NOT NULL DEFAULT false
);
