-- Content-addressed, immutable copies of an architecture. Versions, analyses and simulations all point here.
create table architecture_snapshot (
    id              uuid primary key,
    project_id      uuid        not null references architecture_project (id) on delete cascade,
    hash            char(64)    not null,
    model           jsonb       not null,
    component_count integer     not null,
    created_at      timestamptz not null,
    unique (project_id, hash)
);

create table architecture_version (
    id            uuid primary key,
    project_id    uuid         not null references architecture_project (id) on delete cascade,
    number        integer      not null check (number > 0),
    name          varchar(120) not null,
    description   text         not null default '',
    snapshot_id   uuid         not null references architecture_snapshot (id),
    restored_from integer,
    created_at    timestamptz  not null,
    unique (project_id, number)
);

create function reject_update() returns trigger language plpgsql as $$
begin
    raise exception '% rows are immutable', tg_table_name using errcode = 'restrict_violation';
end $$;
create trigger architecture_version_immutable before update on architecture_version
    for each row execute function reject_update();
create trigger architecture_snapshot_immutable before update on architecture_snapshot
    for each row execute function reject_update();

create table analysis_rule_configuration (
    rule_id           varchar(10) primary key,
    enabled           boolean     not null default true,
    severity_override varchar(10),
    parameters        jsonb       not null default '{}',
    updated_at        timestamptz not null,
    lock_version      bigint      not null default 0
);

create table analysis_execution (
    id             uuid primary key,
    project_id     uuid        not null references architecture_project (id) on delete cascade,
    snapshot_id    uuid        not null references architecture_snapshot (id),
    version_id     uuid references architecture_version (id),
    version_number integer,
    duration_ms    bigint      not null,
    metrics        jsonb       not null,
    rule_outcomes  jsonb       not null,
    created_at     timestamptz not null
);
create index idx_analysis_project on analysis_execution (project_id, created_at desc);
create index idx_analysis_snapshot on analysis_execution (snapshot_id);

create table analysis_finding (
    id             uuid primary key,
    execution_id   uuid        not null references analysis_execution (id) on delete cascade,
    position       integer     not null,
    rule_id        varchar(10) not null,
    category       varchar(20) not null,
    severity       varchar(10) not null check (severity in ('INFO', 'LOW', 'MEDIUM', 'HIGH', 'CRITICAL')),
    status         varchar(30) not null,
    component_ids  jsonb       not null default '[]',
    connection_ids jsonb       not null default '[]',
    evidence       jsonb       not null default '{}'
);
create index idx_finding_execution on analysis_finding (execution_id, position);

create table architecture_score (
    id           uuid primary key,
    project_id   uuid          not null references architecture_project (id) on delete cascade,
    execution_id uuid          not null unique references analysis_execution (id) on delete cascade,
    overall      numeric(5, 2) not null check (overall between 0 and 100),
    coverage     numeric(5, 2) not null check (coverage between 0 and 100),
    dimensions   jsonb         not null,
    created_at   timestamptz   not null
);
create index idx_score_project on architecture_score (project_id, created_at desc);

create table architecture_decision_record (
    id                    uuid primary key,
    project_id            uuid         not null references architecture_project (id) on delete cascade,
    number                integer      not null,
    title                 varchar(160) not null,
    status                varchar(20)  not null check (status in ('PROPOSED', 'ACCEPTED', 'REJECTED', 'DEPRECATED', 'SUPERSEDED')),
    content               jsonb        not null,
    component_ids         jsonb        not null default '[]',
    related_ids           jsonb        not null default '[]',
    version_id            uuid references architecture_version (id),
    ai_suggested          boolean      not null default false,
    created_at            timestamptz  not null,
    updated_at            timestamptz  not null,
    lock_version          bigint       not null default 0,
    unique (project_id, number)
);
create table architecture_decision_revision (
    id          uuid primary key,
    decision_id uuid         not null references architecture_decision_record (id) on delete cascade,
    revision    integer      not null,
    title       varchar(160) not null,
    status      varchar(20)  not null,
    content     jsonb        not null,
    created_at  timestamptz  not null,
    unique (decision_id, revision)
);
