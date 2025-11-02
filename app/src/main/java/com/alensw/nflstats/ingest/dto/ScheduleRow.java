package com.alensw.nflstats.ingest.dto;

import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;

@Data
@Builder
public class ScheduleRow {
  private String gameId;
  private Integer season;
  private Integer week;
  private String seasonType;       // REG/POST/PRE
  private LocalDate gameDate;

  private String gametimeEt;       // opcional: "HH:mm"
  private String kickoffTz;        // "America/New_York", etc.

  private String homeTeam;
  private String awayTeam;
  private Integer homeScore;
  private Integer awayScore;

  private String stadium;
  private String city;
  private String state;
  private String roof;
  private String surface;
  private Integer attendance;
  private Integer durationMin;

  private String homeCoach;
  private String awayCoach;
  private String referee;
  private String tv;
  private String homeQb;
  private String awayQb;
}
