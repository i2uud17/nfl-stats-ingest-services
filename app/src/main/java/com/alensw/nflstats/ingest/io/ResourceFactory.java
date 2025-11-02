package com.alensw.nflstats.ingest.io;

import org.springframework.core.io.*;

import java.net.URI;
import java.net.URL;
import java.nio.file.Paths;

public final class ResourceFactory {
  private ResourceFactory(){}

  public static Resource from(String uriOrPath) throws Exception {
    if (uriOrPath == null || uriOrPath.isBlank()) throw new IllegalArgumentException("source is empty");
    if (uriOrPath.startsWith("file:")) {
      return new FileSystemResource(Paths.get(new URI(uriOrPath)).toFile());
    } else if (uriOrPath.startsWith("http://") || uriOrPath.startsWith("https://")) {
      URL url = new URI(uriOrPath).toURL();
      return new UrlResource(url);
    } else {
      // ruta local sin esquema
      return new FileSystemResource(uriOrPath);
    }
  }

  /** Envuelve un resource si termina en .gz para descomprimir on-the-fly */
  public static Resource maybeGzip(Resource delegate) {
    String name = delegate.getFilename();
    if (name != null && name.toLowerCase().endsWith(".gz")) {
      return new GzipResource(delegate);
    }
    return delegate;
  }
}
