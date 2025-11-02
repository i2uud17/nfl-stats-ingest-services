package com.alensw.nflstats.ingest;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.UrlResource;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;

@Component
public class SourceLocator {

    @Value("${ingest.sources.schedules}")
    private String schedulesTpl;

    @Value("${ingest.sources.pbp}")
    private String pbpTpl;

    @Value("${ingest.drop-folder.inbox}")
    private String inboxDir;

    public URI schedulesUri(int season) {
        return URI.create(schedulesTpl.replace("{season}", String.valueOf(season)));
    }

    public URI pbpUri(int season) {
        return URI.create(pbpTpl.replace("{season}", String.valueOf(season)));
    }

    /** Fallback local: si existe un archivo con ese patrón en el inbox, úsalo */
    public Resource fallbackLocal(String filename) throws Exception {
        Path p = Path.of(inboxDir, filename);
        if (Files.exists(p)) {
            return new UrlResource(p.toUri());
        }
        return null;
    }
}
