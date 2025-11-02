package com.alensw.nflstats.scheduler;

import com.alensw.nflstats.ingest.SourceLocator;
import com.alensw.nflstats.ingest.runs.IngestRunRepository;
import com.alensw.nflstats.ingest.HashingUtil;
import org.springframework.batch.core.*;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.core.io.Resource;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.InputStream;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Map;

@Component
public class DailySchedulesScheduler {

  private final JobLauncher launcher;
  private final Job schedulesJob;
  private final SourceLocator sources;
  private final IngestRunRepository runs;

  public DailySchedulesScheduler(JobLauncher launcher, Job schedulesJob,
                                 SourceLocator sources, IngestRunRepository runs) {
    this.launcher = launcher;
    this.schedulesJob = schedulesJob;
    this.sources = sources;
    this.runs = runs;
  }

  // Diario 06:00 MX (America/Mexico_City)
  @Scheduled(cron = "0 0 6 * * *", zone = "America/Mexico_City")
  public void runTodaySeason() {
    int season = currentSeason();
    try {
      var uri = sources.schedulesUri(season);
      var res = new org.springframework.core.io.UrlResource(uri);
      String sha;
      try (InputStream in = res.getInputStream()) { sha = HashingUtil.sha256Hex(in); }

      if (runs.existsSUCCESSBySourceAndHash(uri.toString(), sha)) {
        long rid = runs.startOrRestartRun(uri.toString(), sha, Map.of("note","scheduler-duplicate"));
        runs.finishRun(rid, "skipped", 0L, Map.of("reason","duplicate"));
        return;
      }
      long rid = runs.startOrRestartRun(uri.toString(), sha, Map.of("scheduler","daily"));
      JobParameters params = new JobParametersBuilder()
          .addString("dataset", "schedules")
          .addString("source", uri.toString())
          .addString("sha256", sha)
          .addLong("runId", rid)
          .addLong("ts", System.currentTimeMillis())
          .toJobParameters();

      launcher.run(schedulesJob, params);
    } catch (Exception e) {
      // En Fase 9 haremos alerta/notify; por ahora solo registro del run como failed.
      long rid = runs.startOrRestartRun("auto:schedules:" + season, "sha256-error", Map.of("err","init"));
      runs.finishRun(rid, "failed", 0L, Map.of("exception", e.getClass().getSimpleName()));
    }
  }

  private int currentSeason() {
    // Simplificado: si el año actual >= febrero, usamos el año actual; si no, el anterior (ajústalo si prefieres)
    var now = ZonedDateTime.now(ZoneId.of("America/Mexico_City"));
    int y = now.getYear();
    return now.getMonthValue() >= 2 ? y : y - 1;
  }
}
