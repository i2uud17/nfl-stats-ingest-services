package com.alensw.nflstats.ingest.runs;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.Map;

@Repository
public class IngestRunRepository {
  private final JdbcTemplate jdbc;
  private final ObjectMapper om = new ObjectMapper();

  public IngestRunRepository(JdbcTemplate jdbc) { this.jdbc = jdbc; }

  /** Devuelve true SOLO si ya hubo un run SUCCESS para ese (source, sha) */
  public boolean existsSUCCESSBySourceAndHash(String sourceName, String sha256) {
    Boolean exists = jdbc.queryForObject(
            "SELECT EXISTS (SELECT 1 FROM nfl.ingest_runs " +
                    " WHERE source_name = ? AND sha256 = ? AND status = 'success')",
            Boolean.class, sourceName, sha256
    );
    return Boolean.TRUE.equals(exists);
  }

  /** Obtiene id y status si existe */
  public RunRow findBySourceAndHash(String sourceName, String sha256) {
    return jdbc.query(
            "SELECT id, status FROM nfl.ingest_runs WHERE source_name = ? AND sha256 = ?",
            ps -> { ps.setString(1, sourceName); ps.setString(2, sha256); },
            rs -> rs.next() ? new RunRow(rs.getLong("id"), rs.getString("status")) : null
    );
  }

  /** Inicia run nuevo. Si el UNIQUE choca, hace REINTENTO: lo pone en running y lo reutiliza. */
  public long startOrRestartRun(String sourceName, String sha256, Map<String,Object> meta) {
    String metaJson = toJson(meta);
    // Inserta o, si ya existe, lo reinicia en 'running' y limpia contadores/fechas
    Long id = jdbc.query(
            "INSERT INTO nfl.ingest_runs (source_name, sha256, status, meta) " +
                    "VALUES (?, ?, 'running', ?::jsonb) " +
                    "ON CONFLICT (source_name, sha256) DO UPDATE SET " +
                    "  started_at = now(), finished_at = NULL, rows_ingested = 0, " +
                    "  status = 'running', meta = COALESCE(nfl.ingest_runs.meta,'{}'::jsonb) || EXCLUDED.meta " +
                    "RETURNING id",
            ps -> { ps.setString(1, sourceName); ps.setString(2, sha256); ps.setString(3, metaJson); },
            rs -> rs.next() ? rs.getLong(1) : null
    );
    if (id != null) return id;

    // Fallback teórico (no debería ocurrir con RETURNING)
    return jdbc.queryForObject(
            "SELECT id FROM nfl.ingest_runs WHERE source_name = ? AND sha256 = ?",
            Long.class, sourceName, sha256
    );
  }

  public void finishRun(long id, String status, Long rows, Map<String,Object> meta) {
    String metaJson = toJson(meta);
    jdbc.update(
            "UPDATE nfl.ingest_runs " +
                    "SET finished_at = now(), status = ?, rows_ingested = ?, " +
                    "    meta = COALESCE(meta,'{}'::jsonb) || ?::jsonb " +
                    "WHERE id = ?",
            status, rows, metaJson, id
    );
  }

  private String toJson(Map<String,Object> meta) {
    try { return (meta == null || meta.isEmpty()) ? "{}" : om.writeValueAsString(meta); }
    catch (Exception e) { return "{}"; }
  }

  /** POJO simple para id+status */
  public record RunRow(long id, String status) {}
}
