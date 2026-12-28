create table advisor_conversation (
    id         uuid primary key,
    project_id uuid         not null references architecture_project (id) on delete cascade,
    title      varchar(160) not null,
    created_at timestamptz  not null,
    updated_at timestamptz  not null
);
create index idx_conversation_project on advisor_conversation (project_id, updated_at desc);

create table advisor_message (
    id                uuid primary key,
    conversation_id   uuid        not null references advisor_conversation (id) on delete cascade,
    role              varchar(10) not null check (role in ('USER', 'ASSISTANT')),
    content           text        not null,
    saved             boolean     not null default false,
    complete          boolean     not null default true,
    model             varchar(80),
    prompt_tokens     integer,
    completion_tokens integer,
    duration_ms       bigint,
    created_at        timestamptz not null
);
create index idx_message_conversation on advisor_message (conversation_id, created_at);
