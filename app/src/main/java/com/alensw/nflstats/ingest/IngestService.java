package com.alensw.nflstats.ingest;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

@Service
public class IngestService {
    private static final Logger log = LoggerFactory.getLogger(IngestService.class);

    public String ping() {
        log.debug("IngestService.ping()");
        return "ok";
    }
}
