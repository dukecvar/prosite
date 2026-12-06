-- All bio, summary, title and resume text below is PLACEHOLDER content to be replaced by Duke.
-- The email and phone are fake placeholders (reserved .invalid domain, 555 exchange); set the real ones via the admin editor or a private migration.
insert into profile (id, name, titles, location, bio_md, summary_md, linkedin_url, github_url, email, phone)
values (
    1,
    'Duke Cvar',
    array['Placeholder Title One', 'Placeholder Title Two', 'Placeholder Title Three'],
    'Fort Collins, Colorado · Denver (hybrid) · Remote',
    'PLACEHOLDER BIO: this text is a stand-in and will be replaced with the real bio.',
    'PLACEHOLDER SUMMARY: this text is a stand-in and will be replaced with the real summary.',
    'https://www.linkedin.com/in/dukecvar/',
    'https://github.com/dukecvar',
    'hidden@example.invalid',
    '+1-555-010-0100'
);

insert into projects (slug, name, url, description, sort_order) values
    ('bridgespeak', 'BridgeSpeak.ai', 'https://bridgespeak.ai',
     'PLACEHOLDER DESCRIPTION: BridgeSpeak.ai project summary to be replaced.', 1),
    ('dinkylink', 'DinkyLink', null,
     'PLACEHOLDER DESCRIPTION: DinkyLink is not public yet; real description to be added.', 2);

insert into resumes (type, content_md, is_current) values
    ('brief', E'# Duke Cvar\n\nPLACEHOLDER BRIEF RESUME: this text is a stand-in and will be replaced.', true),
    ('full', E'# Duke Cvar\n\nPLACEHOLDER FULL RESUME: this text is a stand-in and will be replaced.', true);
