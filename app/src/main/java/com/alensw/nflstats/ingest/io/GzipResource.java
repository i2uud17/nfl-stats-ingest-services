package com.alensw.nflstats.ingest.io;

import org.springframework.core.io.Resource;

import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.URL;
import java.util.zip.GZIPInputStream;

public final class GzipResource implements Resource {
  private final Resource delegate;

  public GzipResource(Resource delegate) { this.delegate = delegate; }

  @Override public boolean exists() { return delegate.exists(); }
  @Override public boolean isReadable() { return delegate.isReadable(); }
  @Override public InputStream getInputStream() throws IOException {
    return new GZIPInputStream(delegate.getInputStream());
  }
  @Override public boolean isOpen() { return false; }
  @Override public boolean isFile() { return false; }
  @Override public URL getURL() throws IOException { return delegate.getURL(); }
  @Override public URI getURI() throws IOException { return delegate.getURI(); }
  @Override public File getFile() throws IOException { throw new FileNotFoundException("not a file"); }
  @Override public long contentLength() throws IOException { return -1; }
  @Override public long lastModified() throws IOException { return delegate.lastModified(); }
  @Override public Resource createRelative(String relativePath) throws IOException { return delegate.createRelative(relativePath); }
  @Override public String getFilename() { return delegate.getFilename(); }
  @Override public String getDescription() { return "GZIP(" + delegate.getDescription() + ")"; }
}
