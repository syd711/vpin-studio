package de.mephisto.vpin.ui.players.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.ui.util.AvatarImageUtil;
import de.mephisto.vpin.ui.util.ProgressModel;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import eu.hansolo.tilesfx.Tile;
import javafx.application.Platform;
import javafx.scene.image.Image;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileInputStream;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.concurrent.FutureTask;

public class AvatarGeneratorProgressModel extends ProgressModel<File> {
  private final static Logger LOG = LoggerFactory.getLogger(AvatarGeneratorProgressModel.class);

  private final Tile avatar;
  private List<File> files;
  private final Iterator<File> avatarIterator;

  public AvatarGeneratorProgressModel(Tile avatar, File avatarFile) {
    super(Messages.get("players.player_edit.generating_avatar"));
    this.avatar = avatar;
    this.files = Arrays.asList(avatarFile);
    this.avatarIterator = files.iterator();
  }

  @Override
  public boolean isShowSummary() {
    return false;
  }

  @Override
  public int getMax() {
    return files.size();
  }

  @Override
  public boolean isIndeterminate() {
    return true;
  }

  @Override
  public boolean hasNext() {
    return this.avatarIterator.hasNext();
  }

  @Override
  public File getNext() {
    return avatarIterator.next();
  }

  @Override
  public String nextToString(File f) {
    return "";
  }

  /**
   * Adds the cropped avatar file to the results, or an error String if the image could not be processed.
   */
  @Override
  public void processNext(ProgressResultModel progressResultModel, File file) {
    try {
      File cropped = AvatarImageUtil.createAvatar(file);
      Image image;
      try (FileInputStream in = new FileInputStream(cropped)) {
        image = new Image(in);
      }
      if (image.isError()) {
        throw new IllegalStateException(String.valueOf(image.getException()));
      }
      FutureTask<Object> futureTask = new FutureTask<>(() -> avatar.setImage(image), null);
      Platform.runLater(futureTask);
      futureTask.get();
      progressResultModel.getResults().add(cropped);
    }
    catch (Exception ex) {
      LOG.error("Failed to crop avatar image: {}", ex.getMessage(), ex);
      progressResultModel.getResults().add(Messages.get("players.player_edit.avatar_failed", String.valueOf(ex.getMessage())));
    }
  }

}
