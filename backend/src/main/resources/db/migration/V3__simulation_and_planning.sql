create table simulation_scenario (
    id           uuid primary key,
    project_id   uuid         not null references architecture_project (id) on delete cascade,
    name         varchar(120) not null,
    config       jsonb        not null,
    created_at   timestamptz  not null,
    updated_at   timestamptz  not null,
    lock_version bigint       not null default 0
);
create index idx_scenario_project on simulation_scenario (project_id, updated_at desc);

create table simulation_execution (
    id             uuid primary key,
    project_id     uuid         not null references architecture_project (id) on delete cascade,
    snapshot_id    uuid         not null references architecture_snapshot (id),
    version_id     uuid references architecture_version (id),
    version_number integer,
    scenario_id    uuid references simulation_scenario (id) on delete set null,
    name           varchar(120) not null,
    status         varchar(20)  not null check (status in ('RUNNING', 'COMPLETED', 'CANCELLED', 'FAILED')),
    config         jsonb        not null,
    summary        jsonb,
    frames         jsonb,
    duration_ms    bigint,
    created_at     timestamptz  not null
);
create index idx_simulation_project on simulation_execution (project_id, created_at desc);

create table simulation_event (
    id           uuid primary key,
    execution_id uuid             not null references simulation_execution (id) on delete cascade,
    sequence     integer          not null,
    at_second    double precision not null,
    type         varchar(40)      not null,
    component_id uuid,
    connection_id uuid,
    from_state   varchar(20),
    to_state     varchar(20),
    detail       jsonb            not null default '{}',
    unique (execution_id, sequence)
);

create table capacity_plan (
    id             uuid primary key,
    project_id     uuid         not null references architecture_project (id) on delete cascade,
    snapshot_id    uuid         not null references architecture_snapshot (id),
    version_number integer,
    name           varchar(120) not null,
    parameters     jsonb        not null,
    result         jsonb        not null,
    created_at     timestamptz  not null
);
create index idx_capacity_project on capacity_plan (project_id, created_at desc);

create table cost_estimate (
    id             uuid primary key,
    project_id     uuid           not null references architecture_project (id) on delete cascade,
    snapshot_id    uuid           not null references architecture_snapshot (id),
    version_number integer,
    name           varchar(120)   not null,
    currency       char(3)        not null,
    monthly_total  numeric(19, 4) not null,
    parameters     jsonb          not null,
    result         jsonb          not null,
    created_at     timestamptz    not null
);
create index idx_cost_project on cost_estimate (project_id, created_at desc);
