package de.mephisto.vpin.ui.backglassmanager;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.directb2s.DirectB2S;
import de.mephisto.vpin.restclient.directb2s.ScoreViewDmdResult;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Iterator;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

import static de.mephisto.vpin.ui.Studio.client;

/**
 * Places the DMD on the active backglasses of an emulator for the B2S plugin of VPX 10.9. The server skips the ones
 * that do not need it.
 */
public class BackglassManagerPlaceDmdProgressModel extends ProgressModel<DirectB2S> {
  private final static Logger LOG = LoggerFactory.getLogger(BackglassManagerPlaceDmdProgressModel.class);

  private final List<DirectB2S> backglasses;
  private final Iterator<DirectB2S> iterator;

  private final AtomicInteger placed = new AtomicInteger();
  /** placed, but the DMD area was not detected */
  private final List<DirectB2S> centered = new CopyOnWriteArrayList<>();
  private final List<DirectB2S> failed = new CopyOnWriteArrayList<>();
  private volatile DirectB2S current;

  public BackglassManagerPlaceDmdProgressModel(List<DirectB2S> backglasses) {
    super(Messages.get("backglass.sidebar.place_dmd"));
    this.backglasses = backglasses;
    this.iterator = backglasses.iterator();
  }

  public int getPlaced() {
    return placed.get();
  }

  public List<DirectB2S> getCentered() {
    return centered;
  }

  public List<DirectB2S> getFailed() {
    return failed;
  }

  @Override
  public void cancel() {
    // the running request is interrupted, this is not a failure of the backglass
    DirectB2S interrupted = current;
    failed.removeIf(b -> b == interrupted);
    current = null;
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return backglasses.size();
  }

  @Override
  public boolean hasNext() {
    return iterator.hasNext();
  }

  @Override
  public DirectB2S getNext() {
    return iterator.next();
  }

  @Override
  public String nextToString(DirectB2S b) {
    return b.getName();
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, DirectB2S b) {
    current = b;
    ScoreViewDmdResult result;
    try {
      result = client.getBackglassServiceClient().placeScoreViewDmd(b.getEmulatorId(), b.getVersion(0));
    }
    catch (Exception e) {
      if (current != b) {
        return;
      }
      LOG.error("Failed to place the DMD on {}: {}", b.getFileName(), e.getMessage(), e);
      result = ScoreViewDmdResult.FAILED;
    }
    progressResultModel.addProcessed();
    if (result != null && result.isPlaced()) {
      placed.incrementAndGet();
      if (result == ScoreViewDmdResult.PLACED_CENTERED) {
        centered.add(b);
      }
    }
    else if (result != ScoreViewDmdResult.SKIPPED) {
      failed.add(b);
    }
  }
}
