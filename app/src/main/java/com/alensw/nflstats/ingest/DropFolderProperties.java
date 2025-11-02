package com.alensw.nflstats.ingest;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "ingest.drop-folder")
public class DropFolderProperties {
    /**
     * Ruta al inbox de ingestión (se usará en Fase 5).
     * Ej: ingest/drop/inbox
     */
    private String inbox = "ingest/drop/inbox";

    public String getInbox() { return inbox; }
    public void setInbox(String inbox) { this.inbox = inbox; }
}

