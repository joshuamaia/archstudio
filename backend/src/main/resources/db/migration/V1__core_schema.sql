create table architecture_project (
    id              uuid primary key,
    name            varchar(120) not null check (length(trim(name)) > 0),
    description     text         not null default '',
    category        varchar(60)  not null,
    tags            jsonb        not null default '[]',
    requirements    text         not null default '',
    status          varchar(20)  not null check (status in ('DRAFT', 'ACTIVE', 'ARCHIVED')),
    favorite        boolean      not null default false,
    current_version integer      not null default 0 check (current_version >= 0),
    template_id     varchar(60),
    created_at      timestamptz  not null,
    updated_at      timestamptz  not null,
    lock_version    bigint       not null default 0
);
create index idx_project_updated on architecture_project (updated_at desc);
create index idx_project_status on architecture_project (status);
create index idx_project_tags on architecture_project using gin (tags);

-- One working copy per project. Its lock_version is the revision used for optimistic concurrency in the designer.
create table architecture_workspace (
    project_id   uuid primary key references architecture_project (id) on delete cascade,
    groups       jsonb       not null default '[]',
    updated_at   timestamptz not null,
    lock_version bigint      not null default 0
);

create table component_template (
    type               varchar(60) primary key check (type ~ '^[A-Z][A-Z0-9_]*$'),
    category           varchar(20)  not null,
    name               varchar(80)  not null,
    icon               varchar(40)  not null,
    description_en     varchar(400) not null default '',
    description_pt     varchar(400) not null default '',
    default_properties jsonb        not null default '{}',
    property_keys      jsonb        not null default '[]',
    custom             boolean      not null default false,
    position           integer      not null default 0,
    created_at         timestamptz  not null,
    updated_at         timestamptz  not null,
    lock_version       bigint       not null default 0
);

create table architecture_component (
    id          uuid primary key,
    project_id  uuid             not null references architecture_workspace (project_id) on delete cascade,
    type        varchar(60)      not null references component_template (type),
    category    varchar(20)      not null,
    name        varchar(120)     not null,
    description text             not null default '',
    x           double precision not null,
    y           double precision not null,
    group_id    uuid,
    properties  jsonb            not null default '{}',
    position    integer          not null,
    unique (project_id, id)
);
create index idx_component_project on architecture_component (project_id, position);
create index idx_component_type on architecture_component (type);

create table architecture_connection (
    id         uuid primary key,
    project_id uuid        not null references architecture_workspace (project_id) on delete cascade,
    source_id  uuid        not null,
    target_id  uuid        not null,
    protocol   varchar(20) not null,
    async      boolean     not null,
    label      varchar(120) not null default '',
    properties jsonb       not null default '{}',
    position   integer     not null,
    check (source_id <> target_id),
    unique (project_id, source_id, target_id, protocol) deferrable initially deferred,
    -- Both ends must belong to the same project as the connection.
    foreign key (project_id, source_id) references architecture_component (project_id, id) on delete cascade deferrable initially deferred,
    foreign key (project_id, target_id) references architecture_component (project_id, id) on delete cascade deferrable initially deferred
);
create index idx_connection_target on architecture_connection (project_id, target_id);

create table architecture_template (
    id          varchar(60) primary key,
    position    integer     not null,
    antipattern boolean     not null default false,
    content     jsonb       not null,
    updated_at  timestamptz not null
);

create table application_settings (
    key        varchar(60) primary key,
    value      jsonb       not null,
    updated_at timestamptz not null
);
