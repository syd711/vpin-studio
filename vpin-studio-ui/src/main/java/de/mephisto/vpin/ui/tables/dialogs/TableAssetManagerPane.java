package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import java.util.Arrays;
import java.util.List;

import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.util.AudioExtractionUtil;
import de.mephisto.vpin.ui.tables.drophandler.TableMediaFileDropEventHandler;
import de.mephisto.vpin.ui.util.FileDragEventHandler;
import javafx.geometry.Insets;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.Pane;

import static de.mephisto.vpin.ui.Studio.Features;

public class TableAssetManagerPane<P extends TableAssetManagerPane.MediaPane> extends Pane {

  @FunctionalInterface
  public interface MediaPaneItemFactory<T> {
    T createPane(TableAssetManagerPane<?> rootPane, String text, VPinScreen screen, String... suffixes);
  }

  public static class MediaPane extends BorderPane {
    protected VPinScreen screen;
    protected String[] suffixes;
        
    public MediaPane(TableAssetManagerPane<?> rootPane, String text, VPinScreen screen, String... suffix) {
      this.screen = screen;
      this.suffixes = suffix;
      rootPane.getChildren().add(this);
    }

    public VPinScreen getScreen() {
      return screen;
    }

    public String[] getSuffixes() {
      return suffixes;
    }
  }


  P audioLaunch;
  P fullDmd;
  P gameInfo;
  P help;
  P topper;
  P backglass;
  P dmd;
  P playfield;
  P audio;
  P loading;
  P other2;
  P wheel;
  P logo;

  List<P> allpanes;

  public TableAssetManagerPane() {
    super();
  }

  public void createPanes(MediaPaneItemFactory<P> itemFactory, boolean embeddedMode) {
    // in Standalone mode, the media is only read by VPX itself, which supports more formats than the other frontends
    MediaPaneItemFactory<P> factory = !Features.IS_STANDALONE ? itemFactory : (rootPane, text, screen, suffixes) ->
        itemFactory.createPane(rootPane, text, screen, VpxMediaFiles.getSuffixes(screen).toArray(new String[0]));
    audioLaunch = factory.createPane(this, getScreenLabel(VPinScreen.AudioLaunch, embeddedMode), VPinScreen.AudioLaunch, "mp3");
    fullDmd = factory.createPane(this, getScreenLabel(VPinScreen.Menu, embeddedMode), VPinScreen.Menu, "mp4", "png", "jpg", "webp");
    gameInfo = factory.createPane(this, getScreenLabel(VPinScreen.GameInfo, embeddedMode), VPinScreen.GameInfo, "mp4", "png", "jpg", "webp");
    help = factory.createPane(this, getScreenLabel(VPinScreen.GameHelp, embeddedMode), VPinScreen.GameHelp, "mp4", "png", "jpg", "webp");
    topper = factory.createPane(this, getScreenLabel(VPinScreen.Topper, embeddedMode), VPinScreen.Topper, "mp4", "png", "jpg", "webp");
    backglass = factory.createPane(this, getScreenLabel(VPinScreen.BackGlass, embeddedMode), VPinScreen.BackGlass, "mp4", "png", "jpg", "webp");
    dmd = factory.createPane(this, getScreenLabel(VPinScreen.DMD, embeddedMode), VPinScreen.DMD, "mp4", "png", "jpg", "webp");
    playfield = factory.createPane(this, getScreenLabel(VPinScreen.PlayField, embeddedMode), VPinScreen.PlayField, "mp4", "png", "jpg", "webp");
    audio = factory.createPane(this, getScreenLabel(VPinScreen.Audio, embeddedMode), VPinScreen.Audio, "mp3");
    loading = factory.createPane(this, getScreenLabel(VPinScreen.Loading, embeddedMode), VPinScreen.Loading, "mp4");
    other2 = factory.createPane(this, getScreenLabel(VPinScreen.Other2, embeddedMode), VPinScreen.Other2, "mp4", "png", "jpg", "webp");
    wheel = factory.createPane(this, getScreenLabel(VPinScreen.Wheel, embeddedMode), VPinScreen.Wheel, "apng", "png", "jpg", "webp");
    logo = factory.createPane(this, getScreenLabel(VPinScreen.Logo, embeddedMode), VPinScreen.Logo, "png", "jpg","webp");

    allpanes = Arrays.asList(
      audioLaunch, fullDmd, gameInfo, help, topper, backglass, dmd, playfield, audio, loading, other2, wheel, logo
    );
  }

  /**
   * The readable name of a screen as shown in the asset manager.
   */
  public static String getScreenLabel(VPinScreen screen, boolean embeddedMode) {
    switch (screen) {
      case AudioLaunch:
        return embeddedMode ? Messages.get("dialog.screen_audio_launch_short") : Messages.get("dialog.screen_audio_launch");
      case Menu:
        return embeddedMode ? Messages.get("dialog.screen_full_dmd") : Messages.get("dialog.screen_apron_full_dmd");
      case GameInfo:
        return Messages.get("dialog.screen_info_flyer");
      case GameHelp:
        return Messages.get("dialog.screen_help");
      case BackGlass:
        return Messages.get("dialog.screen_backglass");
      case PlayField:
        return Messages.get("dialog.screen_playfield");
      case DMD:
        // VPX 10.9 has a single score window
        return Features.IS_STANDALONE ? VpxMediaFiles.TYPE_SCORE_VIEW : screen.name();
      default:
        return screen.name();
    }
  }

  public List<P> getMediaPanes() {
    return allpanes;
  }

  @Override protected double computeMinWidth(double height) {
    final Insets insets = getInsets();
    double width = 100;
    return insets.getLeft() + width + insets.getRight();
  }

  @Override protected double computeMinHeight(double width) {
    final Insets insets = getInsets();
    double height = 150;
    return insets.getTop() + height + insets.getBottom();
  }

  @Override protected double computePrefWidth(double height) {
    final Insets insets = getInsets();
    double prefWidth = 520;
    return insets.getLeft() + prefWidth + insets.getRight();
  }

  @Override protected double computePrefHeight(double width) {
    final Insets insets = getInsets();
    double prefHeight = 800;
    return insets.getTop() + prefHeight + insets.getBottom();
  }

  @Override protected void layoutChildren() {
    final Insets insets = getInsets();
    double width = getWidth();
    double height = getHeight();

    final double minWidth = minWidth(-1);
    final double minHeight = minHeight(-1);
    width = width < minWidth ? minWidth : width;
    height = height < minHeight ? minHeight : height;

    final double insideX = insets.getLeft();
    final double insideY = insets.getTop();
    double insideWidth = width - insideX - insets.getRight() - 1;
    double insideHeight = height - insideY - insets.getBottom() - 1;

    int gutterX = 7;
    int gutterY = 9;

    insideWidth -= 2 * gutterX;
    double col13Height = insideHeight - 8 * gutterY;
    double col2Height = insideHeight - 3 * gutterY;

    double w13 = snapSizeX(insideWidth * 31.0 / 100.0);
    double w2  = snapSizeX(insideWidth * 38.0 / 100.0);

    double x1 = snapPositionX(insideX);
    double x2 = snapPositionX(insideX + w13 + gutterX);
    double x3 = snapPositionX(insideX + w13 + gutterX + w2 + gutterX);

    //------------------------------
    // First column
    double y = snapPositionY(insideY + 2 * gutterY);
    double h = snapSizeY(col13Height * 16.0 / 100.0);

    audioLaunch.resize(w13, h);
    audioLaunch.relocate(x1, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col13Height * 24.0 / 100.0);

    fullDmd.resize(w13, h);
    fullDmd.relocate(x1, y);

    y = snapPositionY(y + h + gutterY);

    gameInfo.resize(w13, h);
    gameInfo.relocate(x1, y);

    y = snapPositionY(y + h + gutterY);

    help.resize(w13, h);
    help.relocate(x1, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col13Height * 12.0 / 100.0 - gutterY);

    logo.resize(w13, h);
    logo.relocate(x1, y);

    //------------------------------
    // Second column
    y = snapPositionY(insideY);
    h = snapSizeY(col2Height * 20.5 / 100.0);

    topper.resize(w2, h);
    topper.relocate(x2, y);

    y = snapPositionY(y + h + gutterY);

    backglass.resize(w2, h);
    backglass.relocate(x2, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col2Height * 16.0 / 100.0);

    dmd.resize(w2, h);
    dmd.relocate(x2, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col2Height * 43.0 / 100.0);

    playfield.resize(w2, h);
    playfield.relocate(x2, y);

    //------------------------------
    // Third column
    y = snapPositionY(insideY + 2 * gutterY);
    h = snapSizeY(col13Height * 16.0 / 100.0);

    audio.resize(w13, h);
    audio.relocate(x3, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col13Height * 36.0 / 100.0);

    loading.resize(w13, h);
    loading.relocate(x3, y);

    y = snapPositionY(y + h + gutterY);
    h = snapSizeY(col13Height * 24.0 / 100.0);

    other2.resize(w13, h);
    other2.relocate(x3, y);

    y = snapPositionY(y + h + gutterY);

    wheel.resize(w13, h);
    wheel.relocate(x3, y);
  }

  public void addListeners(TableAssetManagerDialogController controller) {
    for (MediaPane pane : allpanes) {
      pane.hoverProperty().addListener((observableValue, aBoolean, t1) -> controller.updateState(pane.screen, pane, t1, false));
      pane.setOnMouseClicked(mouseEvent -> controller.updateState(pane.screen, pane, true, true));
    }
  }

  public void setPanesVisibility(List<VPinScreen> supportedScreens) {
    for (MediaPane pane : allpanes) {
      pane.setVisible(supportedScreens.contains(pane.screen));
    }
  }

  public void installFileDragEventHandlers(TableAssetManagerDialogController controller, boolean embeddedMode) {
    for (MediaPane pane : allpanes) {
      FileDragEventHandler.install(this, pane, false, AudioExtractionUtil.getAcceptedSuffixes(pane.screen, pane.suffixes))
        .setOnDragDropped(new TableMediaFileDropEventHandler(controller, pane.screen, pane.suffixes))
        .setEmbeddedMode(embeddedMode);
    }
  }

  public void refreshPanes(TableAssetManagerDialogController controller, VPinScreen screen) {
    for (MediaPane pane : allpanes) {
      controller.updateState(pane.screen, pane, false, screen.equals(pane.screen));
    }
  }
}
