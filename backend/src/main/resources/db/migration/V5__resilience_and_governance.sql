-- Resilience studies and decision governance. Existing rows keep their meaning: every new column has a default.

create table impact_comparison (
    id         uuid primary key,
    project_id uuid         not null references architecture_project (id) on delete cascade,
    name       varchar(120) not null,
    config     jsonb        not null,
    left_side  jsonb        not null,
    right_side jsonb        not null,
    created_at timestamptz  not null
);
create index idx_impact_project on impact_comparison (project_id, created_at desc);

alter table architecture_decision_record drop constraint architecture_decision_record_status_check;
alter table architecture_decision_record
    add constraint architecture_decision_record_status_check
        check (status in ('DRAFT', 'PROPOSED', 'ACCEPTED', 'REJECTED', 'DEPRECATED', 'SUPERSEDED')),
    add column governance   jsonb       not null default '{}',
    add column review_state varchar(20) not null default 'UP_TO_DATE'
        check (review_state in ('UP_TO_DATE', 'REVIEW_REQUIRED', 'UNDER_REVIEW', 'POTENTIAL_CONFLICT'));

alter table architecture_decision_revision
    add column governance    jsonb         not null default '{}',
    add column change_reason varchar(2000) not null default '';

create table decision_review_alert (
    id             uuid primary key,
    project_id     uuid          not null references architecture_project (id) on delete cascade,
    decision_id    uuid          not null references architecture_decision_record (id) on delete cascade,
    trigger_id     uuid,
    trigger_type   varchar(40)   not null,
    source         varchar(20)   not null check (source in ('SAVE', 'PUBLISH', 'MANUAL', 'SCHEDULE', 'SIMULATION')),
    severity       varchar(20)   not null,
    classification varchar(20)   not null check (classification in ('INCOMPATIBLE', 'NEEDS_EVALUATION')),
    status         varchar(20)   not null check (status in ('OPEN', 'ACKNOWLEDGED', 'RESOLVED', 'DISMISSED', 'CLEARED')),
    fingerprint    varchar(200)  not null,
    evidence       jsonb         not null,
    first_seen_at  timestamptz   not null,
    last_seen_at   timestamptz   not null,
    closed_at      timestamptz,
    resolution     varchar(30),
    note           varchar(2000) not null default '',
    lock_version   bigint        not null default 0
);
create index idx_alert_project on decision_review_alert (project_id, status, last_seen_at desc);
-- The same condition never has two open alerts.
create unique index uq_alert_open on decision_review_alert (decision_id, fingerprint)
    where status in ('OPEN', 'ACKNOWLEDGED');

create table decision_evidence (
    id            uuid primary key,
    project_id    uuid        not null references architecture_project (id) on delete cascade,
    decision_id   uuid        not null references architecture_decision_record (id) on delete cascade,
    trigger_id    uuid        not null,
    -- The simulation history is pruned; the evidence keeps its own copy of what matters.
    simulation_id uuid        references simulation_execution (id) on delete set null,
    outcome       varchar(20) not null check (outcome in ('CONFIRMED', 'VIOLATED', 'INCONCLUSIVE')),
    evidence      jsonb       not null,
    created_at    timestamptz not null
);
create index idx_evidence_decision on decision_evidence (decision_id, created_at desc);

create table governance_event (
    id          uuid primary key,
    project_id  uuid          not null references architecture_project (id) on delete cascade,
    decision_id uuid references architecture_decision_record (id) on delete cascade,
    alert_id    uuid references decision_review_alert (id) on delete cascade,
    type        varchar(40)   not null,
    note        varchar(2000) not null default '',
    created_at  timestamptz   not null
);
create index idx_governance_event on governance_event (project_id, created_at desc);

create table governance_assessment (
    id               uuid primary key,
    project_id       uuid          not null references architecture_project (id) on delete cascade,
    version_number   integer       not null,
    source           varchar(20)   not null,
    resilience_score numeric(5, 1),
    governance_score numeric(5, 1),
    drift_score      numeric(5, 1) not null,
    open_alerts      integer       not null,
    pending_reviews  integer       not null,
    metrics          jsonb         not null,
    created_at       timestamptz   not null
);
create index idx_assessment_project on governance_assessment (project_id, created_at desc);
