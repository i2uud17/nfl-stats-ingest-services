-- Agrega la columna que Spring Batch 5.x espera en BATCH_STEP_EXECUTION
-- La tabla está en el esquema 'nfl' por tu search_path (o califícala si prefieres).

ALTER TABLE BATCH_STEP_EXECUTION
  ADD COLUMN IF NOT EXISTS CREATE_TIME TIMESTAMP;

-- Inicializa CREATE_TIME con START_TIME (si existe), o now() como fallback
UPDATE BATCH_STEP_EXECUTION
SET CREATE_TIME = COALESCE(START_TIME, now())
WHERE CREATE_TIME IS NULL;

-- Asegura NOT NULL (Spring Batch la usa siempre)
ALTER TABLE BATCH_STEP_EXECUTION
  ALTER COLUMN CREATE_TIME SET NOT NULL;
