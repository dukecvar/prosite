create table admin_sessions (
    token_hash   text primary key,
    created_at   timestamptz not null,
    last_seen_at timestamptz not null,
    expires_at   timestamptz not null
);

create table messages (
    id         serial primary key,
    from_name  text not null,
    from_email text not null,
    subject    text not null,
    body       text not null,
    read       boolean not null default false,
    created_at timestamptz not null default now()
);

create index messages_created_at_idx on messages (created_at desc);
