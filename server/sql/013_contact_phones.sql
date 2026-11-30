ALTER TABLE user_profiles
    ADD COLUMN alternate_phone text CHECK (alternate_phone ~ '^(3[0-9]{9}|[+][1-9][0-9]{6,14})$'),
    ADD CONSTRAINT user_profiles_distinct_phones CHECK (
        regexp_replace(phone, '^[+]57(3[0-9]{9})$', '\1') <>
        regexp_replace(alternate_phone, '^[+]57(3[0-9]{9})$', '\1')
    );

ALTER TABLE appointments
    ADD COLUMN contacts_configured boolean NOT NULL DEFAULT false,
    ADD COLUMN contact_phone text CHECK (contact_phone ~ '^(3[0-9]{9}|[+][1-9][0-9]{6,14})$'),
    ADD COLUMN alternate_contact_phone text CHECK (alternate_contact_phone ~ '^(3[0-9]{9}|[+][1-9][0-9]{6,14})$'),
    ADD CONSTRAINT appointments_contact_source CHECK (
        contacts_configured OR (contact_phone IS NULL AND alternate_contact_phone IS NULL)
    );
