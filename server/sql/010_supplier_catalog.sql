ALTER TABLE products
    ADD COLUMN supplier_page_url text CHECK (
        char_length(supplier_page_url) BETWEEN 9 AND 2048 AND supplier_page_url LIKE 'https://%'
    ),
    ADD COLUMN supplier_photo_url text CHECK (
        char_length(supplier_photo_url) BETWEEN 9 AND 2048 AND supplier_photo_url LIKE 'https://%'
    ),
    ADD CONSTRAINT supplier_photo_needs_source CHECK (supplier_photo_url IS NULL OR supplier_page_url IS NOT NULL);
