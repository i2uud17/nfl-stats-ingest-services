-- V2__core_tables.sql
-- Core DDL for NFL stats warehouse
-- PostgreSQL 17.x

-- ============================================================================
-- 0) Schema
-- ============================================================================
CREATE SCHEMA IF NOT EXISTS nfl;

-- ============================================================================
-- 2) Tables
-- ============================================================================

-- 2.1) Schedules
CREATE TABLE IF NOT EXISTS nfl.schedules (
    game_id           TEXT        PRIMARY KEY,
    season            INT         NOT NULL,
    week              INT         NOT NULL,
    season_type       TEXT        NOT NULL DEFAULT 'REG',     -- REG/POST/PRE
    game_date         DATE        NOT NULL,
    gametime_et       TIME,
    kickoff_tz        TEXT,
    home_team         TEXT        NOT NULL,
    away_team         TEXT        NOT NULL,
    home_score        INT,
    away_score        INT,
    result_margin     INT GENERATED ALWAYS AS (COALESCE(home_score,0) - COALESCE(away_score,0)) STORED,
    stadium           TEXT,
    city              TEXT,
    state             TEXT,
    roof              TEXT,
    surface           TEXT,
    attendance        INT,
    duration_min      INT,
    home_coach        TEXT,
    away_coach        TEXT,
    referee           TEXT,
    tv                TEXT,
    home_qb           TEXT,
    away_qb           TEXT,
    created_at        TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_schedules_season_week   ON nfl.schedules (season, week);
CREATE INDEX IF NOT EXISTS idx_schedules_teams         ON nfl.schedules (home_team, away_team);
CREATE INDEX IF NOT EXISTS idx_schedules_date          ON nfl.schedules (game_date);
CREATE INDEX IF NOT EXISTS idx_schedules_season_type   ON nfl.schedules (season, season_type);

-- 2.2) Players
CREATE TABLE IF NOT EXISTS nfl.players (
    player_id     TEXT        PRIMARY KEY,
    full_name     TEXT        NOT NULL,
    first_name    TEXT,
    last_name     TEXT,
    position      TEXT,
    height_in     INT,
    weight_lb     INT,
    birthdate     DATE,
    college       TEXT,
    draft_team    TEXT,
    draft_year    INT,
    draft_round   INT,
    draft_pick    INT,
    status        TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_players_name     ON nfl.players (last_name, first_name);
CREATE INDEX IF NOT EXISTS idx_players_position ON nfl.players (position);

-- 2.3) Weekly Rosters
CREATE TABLE IF NOT EXISTS nfl.rosters_weekly (
    season        INT         NOT NULL,
    week          INT         NOT NULL,
    team          TEXT        NOT NULL,
    player_id     TEXT        NOT NULL REFERENCES nfl.players(player_id) ON UPDATE CASCADE,
    jersey_number INT,
    depth_chart   TEXT,
    status        TEXT,
    created_at    TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (season, week, team, player_id)
);

CREATE INDEX IF NOT EXISTS idx_rosters_weekly_team   ON nfl.rosters_weekly (team);
CREATE INDEX IF NOT EXISTS idx_rosters_weekly_player ON nfl.rosters_weekly (player_id);

-- 2.4) Ingest Runs
CREATE TABLE IF NOT EXISTS nfl.ingest_runs (
    id              BIGSERIAL   PRIMARY KEY,
    source_name     TEXT        NOT NULL,
    sha256          TEXT        NOT NULL,
    started_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    finished_at     TIMESTAMPTZ,
    status          TEXT        NOT NULL DEFAULT 'running',
    rows_ingested   INT         DEFAULT 0,
    meta            JSONB       DEFAULT '{}'::jsonb,
    UNIQUE (source_name, sha256)
);

CREATE INDEX IF NOT EXISTS idx_ingest_runs_status_time ON nfl.ingest_runs (status, started_at);
CREATE INDEX IF NOT EXISTS idx_ingest_runs_finished_at ON nfl.ingest_runs (finished_at);

-- 2.5) Play-by-Play (Partitioned)
-- Partition key: season. PK debe incluir 'season'.
CREATE TABLE IF NOT EXISTS nfl.pbp (
    game_id             TEXT        NOT NULL REFERENCES nfl.schedules(game_id) ON UPDATE CASCADE ON DELETE CASCADE,
    season              INT         NOT NULL,
    week                INT         NOT NULL,
    drive               INT         NOT NULL,
    play_id             INT         NOT NULL,
    qtr                 INT,
    clock_mmss          TEXT,
    clock_seconds       INT,
    game_seconds        INT,
    posteam             TEXT,
    defteam             TEXT,
    yardline_100        INT,
    down                INT,
    ydstogo             INT,
    play_type           TEXT,
    yards_gained        INT,
    penalty             BOOLEAN     DEFAULT FALSE,
    description         TEXT,
    pass_location       TEXT,
    run_location        TEXT,
    passer_player_id    TEXT REFERENCES nfl.players(player_id) ON UPDATE CASCADE,
    rusher_player_id    TEXT REFERENCES nfl.players(player_id) ON UPDATE CASCADE,
    receiver_player_id  TEXT REFERENCES nfl.players(player_id) ON UPDATE CASCADE,
    EPA                 NUMERIC(10,6),
    EP_before           NUMERIC(10,6),
    WP_before           NUMERIC(10,6),
    WP_change           NUMERIC(10,6),
    success             BOOLEAN,
    play_timestamp      TIMESTAMPTZ,
    created_at          TIMESTAMPTZ NOT NULL DEFAULT now(),
    PRIMARY KEY (season, game_id, drive, play_id)
) PARTITION BY LIST (season);

-- Índices no-únicos útiles a nivel lógico (se replicarán por partición vía helper)
-- NOTA: un UNIQUE global en (game_id, drive, play_id) no es posible sin incluir 'season'.
-- Vamos a crear índices por partición con el helper.

-- ============================================================================
-- 3) Helper para crear particiones + índices por partición
-- ============================================================================
CREATE OR REPLACE FUNCTION nfl.create_pbp_partition(p_season INT)
RETURNS VOID
LANGUAGE plpgsql
AS $$
DECLARE
    part_table TEXT := format('nfl.pbp_%s', p_season);
BEGIN
    -- Crear partición si no existe
    IF NOT EXISTS (
        SELECT 1
        FROM   pg_class c
        JOIN   pg_namespace n ON n.oid = c.relnamespace
        WHERE  n.nspname = 'nfl'
        AND    c.relname = format('pbp_%s', p_season)
    ) THEN
        EXECUTE format(
            'CREATE TABLE %I PARTITION OF nfl.pbp FOR VALUES IN (%s);',
            part_table, p_season
        );

        -- Índices útiles en la partición
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (week);',           'idx_pbp_week_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (game_id);',        'idx_pbp_game_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (posteam);',        'idx_pbp_posteam_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (defteam);',        'idx_pbp_defteam_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (play_type);',      'idx_pbp_playtype_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (game_seconds);',   'idx_pbp_gameseconds_'||p_season, part_table);
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (EPA);',            'idx_pbp_epa_'||p_season, part_table);

        -- Para búsquedas frecuentes sin season (útil si tu API recibe sólo game_id):
        EXECUTE format('CREATE INDEX IF NOT EXISTS %I ON %I (game_id, drive, play_id);',
                       'idx_pbp_game_drive_play_'||p_season, part_table);
    END IF;
END;
$$;

-- ============================================================================
-- 4) Crear una partición ejemplo (2025) para uso inmediato
-- ============================================================================
SELECT nfl.create_pbp_partition(2025);

-- ============================================================================
-- 5) Trigger updated_at donde aplica
-- ============================================================================
CREATE OR REPLACE FUNCTION nfl.set_updated_at()
RETURNS TRIGGER
LANGUAGE plpgsql
AS $$
BEGIN
    NEW.updated_at := now();
    RETURN NEW;
END;
$$;

DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema='nfl' AND table_name='schedules' AND column_name='updated_at') THEN
        IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_schedules_set_updated_at') THEN
            CREATE TRIGGER trg_schedules_set_updated_at
            BEFORE UPDATE ON nfl.schedules
            FOR EACH ROW
            EXECUTE FUNCTION nfl.set_updated_at();
        END IF;
    END IF;

    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema='nfl' AND table_name='players' AND column_name='updated_at') THEN
        IF NOT EXISTS (SELECT 1 FROM pg_trigger WHERE tgname = 'trg_players_set_updated_at') THEN
            CREATE TRIGGER trg_players_set_updated_at
            BEFORE UPDATE ON nfl.players
            FOR EACH ROW
            EXECUTE FUNCTION nfl.set_updated_at();
        END IF;
    END IF;
END
$$;

-- ============================================================================
-- 6) Vista ligera
-- ============================================================================
CREATE OR REPLACE VIEW nfl.games_basic AS
SELECT
    game_id, season, week, season_type, game_date,
    home_team, away_team, home_score, away_score, result_margin
FROM nfl.schedules;

-- ============================================================================
-- 7) Comentarios
-- ============================================================================
COMMENT ON TABLE nfl.schedules IS 'NFL schedules/games master table';
COMMENT ON COLUMN nfl.schedules.game_id IS 'Canonical game identifier (e.g., 2025_01_BUF_NWE)';
COMMENT ON TABLE nfl.pbp IS 'Play-by-play parent table (partitioned by season; PK = season, game_id, drive, play_id)';
COMMENT ON TABLE nfl.players IS 'Players master (canonical id + biographical)';
COMMENT ON TABLE nfl.rosters_weekly IS 'Weekly roster snapshots by team';
COMMENT ON TABLE nfl.ingest_runs IS 'Provenance and deduplication for ingestions (unique by source_name+sha256)';
