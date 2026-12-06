create table profile (
    id smallint primary key check (id = 1),
    name text not null,
    titles text[] not null,
    location text not null,
    bio_md text not null,
    summary_md text not null,
    linkedin_url text not null,
    github_url text not null,
    email text not null,
    phone text not null
);

create table projects (
    id serial primary key,
    slug text not null unique,
    name text not null,
    url text,
    description text not null,
    sort_order integer not null
);

create table resumes (
    id serial primary key,
    type text not null check (type in ('master', 'brief', 'full')),
    content_md text not null,
    is_current boolean not null default true,
    created_at timestamptz not null default now()
);

create index resumes_type_current_idx on resumes (type, is_current, created_at desc);
