package de.mephisto.vpin.ui.tables.panels;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.emulators.GameEmulatorRepresentation;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.tables.MediaSupport;
import de.mephisto.vpin.ui.tables.ResFileSupport;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.TablesController;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.util.FrontendUtil;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.MenuItem;
import javafx.scene.control.SplitMenuButton;
import javafx.scene.layout.HBox;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

import static de.mephisto.vpin.ui.Studio.*;

public class UploadsButtonController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private HBox root;

  @FXML
  private SplitMenuButton uploadTableBtn;

  @FXML
  private MenuItem backglassUploadItem;

  @FXML
  private MenuItem romsUploadItem;

  @FXML
  private MenuItem iniUploadMenuItem;

  @FXML
  private MenuItem nvUploadMenuItem;

  @FXML
  private MenuItem altSoundUploadItem;

  @FXML
  private MenuItem cfgUploadItem;

  @FXML
  private MenuItem patchItem;

  @FXML
  private MenuItem altColorUploadItem;

  @FXML
  private MenuItem fplItem;

  @FXML
  private MenuItem dmdUploadItem;

  @FXML
  private MenuItem mediaUploadItem;

  @FXML
  private MenuItem musicUploadItem;

  @FXML
  private MenuItem pupPackUploadItem;

  @FXML
  private MenuItem bamCfgUploadItem;

  @FXML
  private MenuItem povItem;

  @FXML
  private MenuItem resItem;

  @FXML
  private MenuItem vbsItem;

  @FXML
  private MenuItem nixItem;

  @FXML
  private MenuItem scvItem;

  private List<GameRepresentation> games = new ArrayList<>();
  private GameEmulatorRepresentation gameEmulator;
  private TablesController tablesController;
  private GameEmulatorRepresentation emulator;

  @FXML
  public void onAltSoundUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    GameRepresentation game = null;
    if (selectedItems != null && !selectedItems.isEmpty()) {
      game = selectedItems.getFirst();
    }
    TableDialogs.openAltSoundUploadDialog(game, null, null, null);
  }

  @FXML
  public void onAltColorUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.openAltColorUploadDialog(selectedItems.getFirst(), null, null, () -> Platform.runLater(() -> {
        tablesController.getTablesSideBarController().getTitledPaneAltColor().setExpanded(true);
      }));
    }
  }

  @FXML
  public void onRomsUpload() {
    TableDialogs.onRomUploads(emulator, getSelection(), null, null);
  }

  @FXML
  public void onCfgUpload() {
    TableDialogs.openCfgUploads(getSelection(), null, null);
  }

  @FXML
  public void onPatchUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.openPatchUpload(selectedItems.getFirst(), null, null, null);
    }
  }

  @FXML
  public void onNvRamUpload() {
    TableDialogs.openNvRamUploads(getSelection(), null, null);
  }


  @FXML
  public void onMusicUpload() {
    GameRepresentation selectedItem = getSelection();
    if (selectedItem != null) {
      TableDialogs.onMusicUploads(null, null, selectedItem.getId(), null);
    }
  }


  @FXML
  public void onPupPackUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.openPupPackUploadDialog(selectedItems.getFirst(), null, null, () -> Platform.runLater(() -> {
        tablesController.getTablesSideBarController().getTitledPaneDirectB2s().setExpanded(true);
      }));
    }
  }

  @FXML
  public void onBackglassUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      GameRepresentation gameRepresentation = selectedItems.getFirst();
      TableDialogs.openBackglassUpload(tablesController, stage, gameRepresentation, null, null);
    }
  }

  @FXML
  public void onIniUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      boolean b = TableDialogs.directUpload(stage, AssetType.INI, selectedItems.getFirst(), null);
      if (b) {
        tablesController.getTablesSideBarController().getTitledPaneTableData().setExpanded(true);
      }
    }
  }

  @FXML
  public void onMediaUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.openMediaUploadDialog(Studio.stage, selectedItems.getFirst(), null, null, null, -1);
    }
  }

  @FXML
  public void onDMDUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.openDMDUploadDialog(selectedItems.getFirst(), null, null, null);
    }
  }

  @FXML
  public void onPOVUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      boolean b = TableDialogs.directUpload(stage, AssetType.POV, selectedItems.getFirst(), null);
      if (b) {
        tablesController.getTablesSideBarController().getTitledPanePov().setExpanded(true);
      }
    }
  }

  @FXML
  public void onFplUpload() {
    TableDialogs.directUpload(stage, AssetType.FPL, null, null);
  }

  @FXML
  public void onBamCfgUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      boolean b = TableDialogs.directUpload(stage, AssetType.BAM_CFG, selectedItems.getFirst(), null);
      if (b) {
        tablesController.getTablesSideBarController().getTitledPanePov().setExpanded(true);
      }
    }
  }

  @FXML
  public void onResUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.directUpload(stage, AssetType.RES, selectedItems.getFirst(), null);
    }
  }

  @FXML
  public void onVbsUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.directUpload(stage, AssetType.VBS, selectedItems.getFirst(), null);
    }
  }

  @FXML
  public void onNixUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.directUpload(stage, AssetType.NIX, selectedItems.getFirst(), null);
    }
  }

  @FXML
  public void onScvUpload() {
    List<GameRepresentation> selectedItems = getSelections();
    if (selectedItems != null && !selectedItems.isEmpty()) {
      TableDialogs.directUpload(stage, AssetType.SCV, selectedItems.getFirst(), null);
    }
  }

  @FXML
  public void onTableUpload() {
    openUploadDialogWithCheck(null);
  }

  public void openUploadDialogWithCheck(@Nullable UploadType uploadType) {
    if (client.getFrontendService().isFrontendRunning()) {
      if (Dialogs.openFrontendRunningWarning(Studio.stage)) {
        openUploadDialog(uploadType);
      }
      return;
    }

    openUploadDialog(uploadType);
  }

  private void openUploadDialog(@Nullable UploadType uploadType) {
    GameRepresentation game = getSelection();
    if (game != null) {
      GameEmulatorRepresentation emu = client.getEmulatorService().getGameEmulator(game.getEmulatorId());
      TableDialogs.openTableUploadDialog(game, emu.getType(), uploadType, null, null);
    }
    else {
      if (gameEmulator != null) {
        TableDialogs.openTableUploadDialog(null, gameEmulator.getType(), uploadType, null, null);
      }
      else {
        TableDialogs.openTableUploadDialog(null, null, uploadType, null, null);
      }
    }
  }

  public void setDisable(boolean b) {
    this.uploadTableBtn.setDisable(b);
  }

  private GameRepresentation getSelection() {
    if (this.games != null && !this.games.isEmpty()) {
      return this.games.getFirst();
    }
    return null;
  }

  private List<GameRepresentation> getSelections() {
    return this.games;
  }

  public void updateVisibility(GameEmulatorRepresentation emulator) {
    this.emulator = emulator;
    boolean vpxEmulator = emulator.isVpxEmulator();
    boolean vpxOrFpEmulator = emulator.isVpxEmulator() || emulator.isFpEmulator();
    boolean fpEmulator = emulator.isFpEmulator();
    boolean mameEmulator = emulator.isMameEmulator();

    this.uploadTableBtn.setVisible(vpxOrFpEmulator || mameEmulator);
    altSoundUploadItem.setVisible(vpxEmulator);
    backglassUploadItem.setVisible(vpxEmulator);
    altColorUploadItem.setVisible(vpxEmulator);
    dmdUploadItem.setVisible(vpxEmulator);
    fplItem.setVisible(fpEmulator);
    patchItem.setVisible(vpxEmulator);
    iniUploadMenuItem.setVisible(vpxEmulator);
    povItem.setVisible(vpxEmulator);
    nvUploadMenuItem.setVisible(vpxEmulator);
    resItem.setVisible(vpxEmulator);
    vbsItem.setVisible(vpxEmulator);
    musicUploadItem.setVisible(vpxEmulator);
    cfgUploadItem.setVisible(vpxEmulator);
    romsUploadItem.setVisible(vpxEmulator || mameEmulator);
    pupPackUploadItem.setVisible(vpxOrFpEmulator);
    bamCfgUploadItem.setVisible(fpEmulator);
    refreshVersionItems();
  }

  /**
   * The items that depend on the VPX version: with "All VPX Tables" the emulator of the selected table decides.
   */
  private void refreshVersionItems() {
    if (emulator == null) {
      return;
    }
    GameRepresentation game = client.getEmulatorService().isAllVpx(emulator) ? getSelection() : null;
    GameEmulatorRepresentation gameEmu = game != null ? client.getEmulatorService().getGameEmulator(game.getEmulatorId()) : null;
    GameEmulatorRepresentation versionEmulator = gameEmu != null ? gameEmu : emulator;

    //Nixie and ScoreView plugin layouts
    nixItem.setVisible(versionEmulator.isVpx109Emulator());
    scvItem.setVisible(versionEmulator.isVpx109Emulator());
    mediaUploadItem.setVisible((emulator.isVpxEmulator() || emulator.isFpEmulator()) && MediaSupport.isSupported(versionEmulator));
  }

  public void setTablesController(TablesController tablesController) {
    this.tablesController = tablesController;
  }

  public void setData(List<GameRepresentation> games, GameEmulatorRepresentation gameEmulator) {
    this.games = games;
    this.gameEmulator = gameEmulator;

    boolean disable = games.size() != 1;
    altSoundUploadItem.setDisable(disable);
    altColorUploadItem.setDisable(disable);
    mediaUploadItem.setDisable(disable);
    povItem.setDisable(disable);
    resItem.setDisable(disable);
    vbsItem.setDisable(disable);
    nixItem.setDisable(disable);
    scvItem.setDisable(disable);
    backglassUploadItem.setDisable(disable);
    iniUploadMenuItem.setDisable(disable);
    musicUploadItem.setDisable(disable);
    refreshVersionItems();
    refreshResItem();
  }

  /**
   * The B2S plugin of VPX 10.9 does not read .res files.
   */
  private void refreshResItem() {
    GameRepresentation game = games.size() == 1 ? games.getFirst() : null;
    if (game == null || emulator == null || !emulator.isVpxEmulator()) {
      return;
    }
    ResFileSupport.checkIgnored(game, ignored -> {
      // the selection may have changed in the meantime
      if (games.size() == 1 && games.getFirst().getId() == game.getId()) {
        resItem.setVisible(!ignored);
      }
    });
  }

  public void setCompact(boolean b) {
    if (!b) {
      uploadTableBtn.setText(Messages.get("tables.uploads_btn.uploads"));
    }
  }

  @Override
  public void initialize(URL location, ResourceBundle resources) {
    this.root.managedProperty().bindBidirectional(this.root.visibleProperty());
    this.uploadTableBtn.managedProperty().bindBidirectional(this.uploadTableBtn.visibleProperty());

    Frontend frontend = client.getFrontendService().getFrontendCached();
    FrontendUtil.replaceName(uploadTableBtn.getTooltip(), frontend);

    if (!Features.PUPPACKS_ENABLED) {
      uploadTableBtn.getItems().remove(pupPackUploadItem);
    }
    if (!Features.MEDIA_ENABLED) {
      uploadTableBtn.getItems().remove(mediaUploadItem);
    }
  }
}
