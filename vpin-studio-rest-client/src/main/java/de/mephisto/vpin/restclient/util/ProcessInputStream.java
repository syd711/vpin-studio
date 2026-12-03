package de.mephisto.vpin.restclient.util;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;

public class ProcessInputStream extends InputStream {

  private InputStream in;
  private final long length;
  private long sumRead;
  private java.util.List<FileUploadProgressListener> listeners;
  private double percent = 0;

  public ProcessInputStream(InputStream inputStream, long length) throws IOException {
    this.in = inputStream;
    listeners = new ArrayList<>();
    sumRead = 0;
    this.length = length;
  }


  @Override
  public int read(byte[] b) throws IOException {
    int readCount = in.read(b);
    evaluatePercent(readCount);
    return readCount;
  }


  @Override
  public int read(byte[] b, int off, int len) throws IOException {
    int readCount = in.read(b, off, len);
    evaluatePercent(readCount);
    return readCount;
  }

  @Override
  public long skip(long n) throws IOException {
    long skip = in.skip(n);
    evaluatePercent(skip);
    return skip;
  }

  @Override
  public int read() throws IOException {
    int read = in.read();
    if (read != -1) {
      evaluatePercent(1);
    }
    return read;
  }

  public ProcessInputStream addListener(FileUploadProgressListener listener) {
    this.listeners.add(listener);
    return this;
  }

  private void evaluatePercent(long readCount) {
    if (readCount <= 0) {
      return;
    }
    sumRead += readCount;
    double value = (double) sumRead / length;
    // large files are read in many small chunks, do not flood the UI with events
    if (value - percent >= 0.002 || sumRead == length) {
      percent = value;
      notifyListener();
    }
  }

  private void notifyListener() {
    for (FileUploadProgressListener listener : listeners) {
      listener.process(percent);
    }
  }
}