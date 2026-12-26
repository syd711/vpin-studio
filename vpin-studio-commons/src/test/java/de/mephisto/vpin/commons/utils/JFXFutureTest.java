package de.mephisto.vpin.commons.utils;

import org.junit.jupiter.api.Test;

import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

public class JFXFutureTest {

  @Test
  void onlyFuturesWithoutContinuationAreUnhandled() {
    IllegalStateException error = new IllegalStateException("failed");
    JFXFuture<String> future = new JFXFuture<>(CompletableFuture.failedFuture(error));
    assertTrue(future.isUnhandled(error));
    assertFalse(future.isUnhandled(new CancellationException()));

    JFXFuture<Void> next = future.thenLater(() -> {
    });
    assertFalse(future.isUnhandled(error));
    assertTrue(next.isUnhandled(error));
  }
}
