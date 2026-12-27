ALTER TABLE item
    DROP COLUMN link_urls,
    ADD COLUMN extra_links JSON NULL;
