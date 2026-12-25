ALTER TYPE attachment_reference_type ADD VALUE IF NOT EXISTS 'ORGANIZATION';

ALTER TABLE organizations
    ADD CONSTRAINT fk_organizations_logo_attachment
        FOREIGN KEY (logo_attachment_id) REFERENCES attachments(id) ON DELETE SET NULL;
