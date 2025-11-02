package com.alensw.nflstats.web;

import com.alensw.nflstats.ingest.HashingUtil;
import com.alensw.nflstats.ingest.io.ResourceFactory;
import com.alensw.nflstats.ingest.runs.IngestRunRepository;
import org.springframework.batch.core.Job;
import org.springframework.batch.core.JobParameters;
import org.springframework.batch.core.JobParametersBuilder;
import org.springframework.batch.core.launch.JobLauncher;
import org.springframework.core.io.Resource;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.InputStream;
import java.util.Map;

@RestController
@RequestMapping("/api/ingest")
public class IngestController {

    private final JobLauncher jobLauncher;
    private final Job schedulesJob;
    private final IngestRunRepository ingestRunRepo;

    public IngestController(JobLauncher jobLauncher, Job schedulesJob, IngestRunRepository ingestRunRepo) {
        this.jobLauncher = jobLauncher;
        this.schedulesJob = schedulesJob;
        this.ingestRunRepo = ingestRunRepo;
    }

    @GetMapping("/ping")
    public ResponseEntity<String> ping() { return ResponseEntity.ok("ok"); }

    /**
     * Ejecuta un job de ingestión de schedules.
     * Ej:
     *  POST /api/ingest/run?dataset=schedules&source=https://github.com/nflverse/nflverse-data/releases/download/schedules/games.csv
     *  POST /api/ingest/run?dataset=schedules&source=file:///C:/data/games.csv
     */
    @PostMapping("/run")
    public ResponseEntity<String> run(@RequestParam String dataset,
                                      @RequestParam String source) throws Exception {
        if (!"schedules".equalsIgnoreCase(dataset)) {
            return ResponseEntity.badRequest().body("dataset no soportado: " + dataset);
        }

        // 1) Calcular SHA del recurso (URL o file)
        var res = ResourceFactory.maybeGzip(ResourceFactory.from(source));
        String sha;
        try (var in = res.getInputStream()) { sha = HashingUtil.sha256Hex(in); }

        // 2) Si ya hay SUCCESS con ese binario → SKIP
        if (ingestRunRepo.existsSUCCESSBySourceAndHash(source, sha)) {
            return ResponseEntity.ok("SKIPPED (duplicate payload: already SUCCESS)");
        }

        // 3) Si existe FAILED/RUNNING, REINTENTAR reusando el mismo id (no genera duplicados)
        var existing = ingestRunRepo.findBySourceAndHash(source, sha);
        if (existing != null && "running".equalsIgnoreCase(existing.status())) {
            return ResponseEntity.ok("ALREADY RUNNING (runId=" + existing.id() + ")");
        }

        long rid = ingestRunRepo.startOrRestartRun(source, sha, Map.of());

        JobParameters params = new JobParametersBuilder()
                .addString("dataset", dataset)
                .addString("source", source)
                .addString("sha256", sha)
                .addLong("runId", rid)
                .addLong("ts", System.currentTimeMillis())
                .toJobParameters();

        jobLauncher.run(schedulesJob, params);
        return ResponseEntity.ok("Job lanzado: " + dataset + " (runId=" + rid + ")");
    }

}
