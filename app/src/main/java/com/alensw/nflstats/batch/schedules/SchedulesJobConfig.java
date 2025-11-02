package com.alensw.nflstats.batch.schedules;

import com.alensw.nflstats.ingest.dto.ScheduleRow;
import com.alensw.nflstats.ingest.io.ResourceFactory;
import com.alensw.nflstats.ingest.runs.IngestRunRepository;
import org.springframework.batch.core.*;
import org.springframework.batch.core.configuration.annotation.JobScope;
import org.springframework.batch.core.configuration.annotation.StepScope;
import org.springframework.batch.core.job.builder.JobBuilder;
import org.springframework.batch.core.listener.JobExecutionListenerSupport;
import org.springframework.batch.core.repository.JobRepository;
import org.springframework.batch.core.step.builder.StepBuilder;
import org.springframework.batch.item.file.FlatFileItemReader;
import org.springframework.batch.item.file.builder.FlatFileItemReaderBuilder;
import org.springframework.batch.item.file.transform.FieldSet;
import org.springframework.batch.item.database.JdbcBatchItemWriter;
import org.springframework.batch.item.database.builder.JdbcBatchItemWriterBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import javax.sql.DataSource;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;

@Configuration
public class SchedulesJobConfig {

  private final JobRepository jobRepository;
  private final PlatformTransactionManager tx;

  public SchedulesJobConfig(JobRepository jobRepository, PlatformTransactionManager tx) {
    this.jobRepository = jobRepository;
    this.tx = tx;
  }

  // ========== LISTENER: cierra el run sí o sí ==========
  @Bean
  @JobScope
  public JobExecutionListener schedulesRunCloser(@Value("#{jobParameters['runId']}") Long runId,
                                                 IngestRunRepository runs) {
    return new JobExecutionListenerSupport() {
      @Override public void afterJob(JobExecution je) {
        if (runId == null || runId < 0) return;
        Long written = je.getStepExecutions().stream().mapToLong(StepExecution::getWriteCount).sum();
        String status = (je.getStatus() == BatchStatus.COMPLETED) ? "success" : "failed";
        runs.finishRun(runId, status, written, Map.of("exit", je.getExitStatus().getExitCode()));
      }
    };
  }

  // ========== JOB ==========
  @Bean
  public Job schedulesJob(Step schedulesStep, JobExecutionListener schedulesRunCloser) {
    return new JobBuilder("schedulesJob", jobRepository)
            .start(schedulesStep)
            .listener(schedulesRunCloser)
            .build();
  }

  // ========== STEP ==========
  @Bean
  public Step schedulesStep(FlatFileItemReader<ScheduleRow> schedulesReader,
                            JdbcBatchItemWriter<ScheduleRow> schedulesWriter) {
    return new StepBuilder("schedulesStep", jobRepository)
            .<ScheduleRow, ScheduleRow>chunk(1000, tx)
            .reader(schedulesReader)
            .writer(schedulesWriter)
            .build();
  }

  // ========== READER (header-aware + alias) ==========
  @Bean
  @StepScope
  public FlatFileItemReader<ScheduleRow> schedulesReader(
          @Value("#{jobParameters['source']}") String source) throws Exception {

    var raw = ResourceFactory.from(source);
    var res = ResourceFactory.maybeGzip(raw);

    // 1) Leer el header real para usar esos nombres
    final String[] header;
    try (var is = res.getInputStream();
         var br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
      String first = br.readLine();
      if (first == null) throw new IllegalStateException("CSV vacío: " + source);
      header = first.split(",", -1); // sin perder columnas vacías
      for (int i = 0; i < header.length; i++) header[i] = header[i].trim();
    }

    // 2) Reader tolerante y mapper por alias
    return new FlatFileItemReaderBuilder<ScheduleRow>()
            .name("schedulesReader")
            .resource(res)
            .linesToSkip(1) // ya leímos el header
            .delimited()
            .delimiter(",")
            .quoteCharacter('"')
            .names(header)
            .strict(false) // tolerante a columnas que falten
            .fieldSetMapper(fs -> {
              String gameId     = coalesce(fs, "game_id");
              Integer season    = intVal(fs, "season");
              Integer week      = intVal(fs, "week");
              String seasonType = coalesce(fs, "season_type", "game_type");
              LocalDate gameDate= dateVal(fs, "game_date", "gameday");
              String gametimeEt = coalesce(fs, "gametime_et", "gametime");
              String kickoffTz  = val(fs, "kickoff_tz");
              String homeTeam   = coalesce(fs, "home_team","home");
              String awayTeam   = coalesce(fs, "away_team","away");
              Integer homeScore = intVal(fs, "home_score","home_points");
              Integer awayScore = intVal(fs, "away_score","away_points");
              String stadium    = val(fs, "stadium");
              String city       = val(fs, "city");
              String state      = val(fs, "state");
              String roof       = val(fs, "roof");
              String surface    = val(fs, "surface");
              Integer attendance= intVal(fs, "attendance");
              Integer duration  = intVal(fs, "duration_min","duration");
              String homeCoach  = val(fs, "home_coach");
              String awayCoach  = val(fs, "away_coach");
              String referee    = val(fs, "referee");
              String tv         = val(fs, "tv");
              String homeQb     = val(fs, "home_qb");
              String awayQb     = val(fs, "away_qb");

              // Valida mínimos para evitar NPE en el writer
              if (gameId == null || season == null) return null;

              return ScheduleRow.builder()
                      .gameId(gameId)
                      .season(season)
                      .week(week)
                      .seasonType(seasonType)
                      .gameDate(gameDate)
                      .gametimeEt(gametimeEt)
                      .kickoffTz(kickoffTz)
                      .homeTeam(homeTeam)
                      .awayTeam(awayTeam)
                      .homeScore(homeScore)
                      .awayScore(awayScore)
                      .stadium(stadium)
                      .city(city)
                      .state(state)
                      .roof(roof)
                      .surface(surface)
                      .attendance(attendance)
                      .durationMin(duration)
                      .homeCoach(homeCoach)
                      .awayCoach(awayCoach)
                      .referee(referee)
                      .tv(tv)
                      .homeQb(homeQb)
                      .awayQb(awayQb)
                      .build();
            })
            .build();
  }

  // ========== WRITER (mínimo y confiable) ==========
  @Bean
  @StepScope
  public JdbcBatchItemWriter<ScheduleRow> schedulesWriter(DataSource ds) {
    String sql =
            "INSERT INTO nfl.schedules " +
                    "(game_id, season, week, season_type, game_date, home_team, away_team, home_score, away_score, created_at, updated_at) " +
                    "VALUES (:gameId, :season, :week, :seasonType, :gameDate, :homeTeam, :awayTeam, :homeScore, :awayScore, now(), now()) " +
                    "ON CONFLICT (game_id) DO UPDATE SET " +
                    " season = EXCLUDED.season," +
                    " week = EXCLUDED.week," +
                    " season_type = EXCLUDED.season_type," +
                    " game_date = EXCLUDED.game_date," +
                    " home_team = EXCLUDED.home_team," +
                    " away_team = EXCLUDED.away_team," +
                    " home_score = EXCLUDED.home_score," +
                    " away_score = EXCLUDED.away_score," +
                    " updated_at = now()";

    return new JdbcBatchItemWriterBuilder<ScheduleRow>()
            .sql(sql)
            .itemSqlParameterSourceProvider(new org.springframework.batch.item.database.BeanPropertyItemSqlParameterSourceProvider<>())
            .dataSource(ds)
            .assertUpdates(false) // no truena si 0 updates en algún batch
            .build();
  }

  // ======= Helpers de mapeo tolerantes =======
  private static String coalesce(FieldSet fs, String... names){
    for (String n : names) { String v = safe(fs, n); if (v != null && !v.isBlank()) return v.trim(); }
    return null;
  }
  private static String val(FieldSet fs, String name){ return coalesce(fs, name); }
  private static Integer intVal(FieldSet fs, String... names){
    String s = coalesce(fs, names); if (s==null) return null;
    try { return Integer.valueOf(s.trim()); } catch(Exception e){ return null; }
  }
  private static LocalDate dateVal(FieldSet fs, String... names){
    String s = coalesce(fs, names); if (s==null) return null;
    try { return LocalDate.parse(s.trim()); } catch(Exception e){ return null; }
  }
  private static String safe(FieldSet fs, String name){
    try { return fs.readString(name); } catch(Exception e){ return null; }
  }
}
