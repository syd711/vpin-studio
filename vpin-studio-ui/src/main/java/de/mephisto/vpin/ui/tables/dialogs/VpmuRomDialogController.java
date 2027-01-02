package de.mephisto.vpin.ui.tables.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.vpmu.VpmuRomInfo;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.jobs.JobPoller;
import de.mephisto.vpin.ui.tables.VpmuSupport;
import de.mephisto.vpin.ui.util.ProgressDialog;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.StudioFileChooser;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Hyperlink;
import javafx.scene.control.Label;
import javafx.scene.control.RadioButton;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.ToggleGroup;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Creates the ROM of a table with VPMU from the software of the machine.
 */
public class VpmuRomDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuRomDialogController.class);

  private static final String PROJECT_URL = "https://github.com/VPMUnleashed/vpmu";
  /** the files the manufacturers offer, see the README of VPMU */
  private static final String[] SOFTWARE_FILES = {"*.zip", "*.7z", "*.iso", "*.spk", "*.bin", "*.img", "*.raw", "*.gz", "*.upd", "*.pkg",
      "*.code", "*.fun", "*.ed", "*.scooby", "*.beetlejuice", "*.looney"};

  @FXML
  private Label versionLabel;

  @FXML
  private Label tableLabel;

  @FXML
  private Label romLabel;

  @FXML
  private Label machineLabel;

  @FXML
  private Label playedByLabel;

  @FXML
  private Label targetFolderLabel;

  @FXML
  private HBox warningBox;

  @FXML
  private Label warningLabel;

  @FXML
  private VBox requirementsBox;

  @FXML
  private Label requirementsLabel;

  @FXML
  private Hyperlink supportLink;

  @FXML
  private TextArea filesText;

  @FXML
  private Button chooseBtn;

  @FXML
  private VBox sourceBox;

  @FXML
  private RadioButton uploadRadio;

  @FXML
  private RadioButton cabinetRadio;

  @FXML
  private Label remoteHint;

  @FXML
  private VBox keyBox;

  @FXML
  private TextField keyText;

  @FXML
  private VBox gameKeyBox;

  @FXML
  private TextField gameKeyText;

  @FXML
  private HBox keyErrorBox;

  @FXML
  private Label keyErrorLabel;

  @FXML
  private Label keyLabel;

  @FXML
  private VBox downloadBox;

  @FXML
  private CheckBox downloadCheckbox;

  @FXML
  private Label downloadSizeLabel;

  @FXML
  private Button createBtn;

  private Stage stage;
  private GameRepresentation game;
  private VpmuRomInfo info;
  private boolean remote;
  @Nullable
  private String supportPage;
  /** the request that failed because of its keys */
  @Nullable
  private VpmuRomRequest failedRequest;
  /** the files of the failed request are still on the server */
  private List<String> keptUploads = List.of();

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    warningBox.managedProperty().bind(warningBox.visibleProperty());
    requirementsBox.managedProperty().bind(requirementsBox.visibleProperty());
    requirementsLabel.managedProperty().bind(requirementsLabel.visibleProperty());
    supportLink.managedProperty().bind(supportLink.visibleProperty());
    downloadSizeLabel.managedProperty().bind(downloadSizeLabel.visibleProperty());
    sourceBox.managedProperty().bind(sourceBox.visibleProperty());
    remoteHint.managedProperty().bind(remoteHint.visibleProperty());
    chooseBtn.managedProperty().bind(chooseBtn.visibleProperty());
    gameKeyBox.managedProperty().bind(gameKeyBox.visibleProperty());
    keyErrorBox.managedProperty().bind(keyErrorBox.visibleProperty());
    keyErrorBox.setVisible(false);
    keyBox.managedProperty().bind(keyBox.visibleProperty());
    downloadBox.managedProperty().bind(downloadBox.visibleProperty());
    createBtn.disableProperty().bind(filesText.textProperty().map(StringUtils::isBlank));
  }

  public void setData(@NonNull Stage stage, @NonNull GameRepresentation game, @NonNull VpmuRomInfo info) {
    this.stage = stage;
    this.game = game;
    this.info = info;

    versionLabel.setText(StringUtils.defaultIfEmpty(info.getInstalledVersion(), "-"));
    tableLabel.setText(game.getGameDisplayName());
    romLabel.setText(info.getRom());
    targetFolderLabel.setText(StringUtils.defaultIfEmpty(info.getRomFolder(), "-"));

    VpmuRomSet exact = VpmuRomSets.get(info.getRom());
    // another version of the same game has the same requirements
    VpmuRomSet set = exact != null ? exact : VpmuRomSets.find(info.getRom());
    boolean playedByVpmu = set != null && set.playedByVpmu();
    machineLabel.setText(exact != null ? exact.title() + " (" + exact.system() + ")" : set != null ? set.system() : "-");
    playedByLabel.setText(Messages.get(playedByVpmu ? "tables.vpmu.played_by_vpmu" : "tables.vpmu.played_by_pinmame"));
    keyBox.setVisible(set != null && set.needsKey());
    gameKeyBox.setVisible(set != null && set.keys() > 1);
    keyLabel.setText(Messages.get(set != null && set.keys() > 1 ? "tables.vpmu.passphrase" : "tables.vpmu.key"));
    downloadBox.setVisible(set != null && set.downloadNeeded());
    downloadSizeLabel.setVisible(set != null && set.downloadSize() > 0);
    downloadSizeLabel.setText(set != null ? Messages.get("tables.vpmu.download_size", String.valueOf(set.downloadSize())) : null);
    refreshRequirements(exact, set);

    List<String> warnings = new ArrayList<>();
    if (exact == null) {
      warnings.add(Messages.get("tables.vpmu.unknown_version", info.getRom()));
    }
    if (playedByVpmu && !info.isPluginEnabled()) {
      warnings.add(Messages.get("tables.vpmu.plugin_missing", StringUtils.defaultString(info.getEmulatorName())));
    }
    warningLabel.setText(String.join("\n", warnings));
    warningBox.setVisible(!warnings.isEmpty());

    // VPMU runs on the server: the files of a remote client are uploaded, unless they already are on the cabinet
    remote = !Studio.client.getSystemService().isLocal();
    ToggleGroup sources = new ToggleGroup();
    uploadRadio.setToggleGroup(sources);
    cabinetRadio.setToggleGroup(sources);
    sourceBox.setVisible(remote);
    uploadRadio.setSelected(true);
    sources.selectedToggleProperty().addListener((observable, oldValue, newValue) -> {
      // the paths are the ones of the other computer
      filesText.clear();
      refreshSource();
    });
    refreshSource();
  }

  /**
   * Shows why the keys of the former attempt did not work, and its input.
   */
  public void setFailedRequest(@NonNull VpmuRomRequest request, @Nullable String error) {
    failedRequest = request;
    if (!keyBox.isVisible()) {
      // not known as encrypted: VPMU tells in the error what it needs
      keyBox.setVisible(true);
      gameKeyBox.setVisible(true);
    }
    keyErrorLabel.setText(error);
    keyErrorBox.setVisible(true);
    keyText.setText(request.keys().get(0));
    gameKeyText.setText(request.keys().get(1));
    downloadCheckbox.setSelected(request.options().isDownload());
    // clears the files
    (request.upload() ? uploadRadio : cabinetRadio).setSelected(true);
    filesText.setText(String.join("\n", request.paths()));
    keptUploads = request.options().getUploads();
    Platform.runLater(keyText::requestFocus);
  }

  /**
   * @return the uploads of the failed request that have not been used again
   */
  @NonNull
  public List<String> getUnusedUploads() {
    return keptUploads;
  }

  /**
   * @param exact the set of the ROM, null for another version: the names of its files are not known then
   */
  private void refreshRequirements(@Nullable VpmuRomSet exact, @Nullable VpmuRomSet set) {
    List<String> texts = new ArrayList<>();
    if (exact != null && !exact.files().isEmpty()) {
      texts.add(Messages.get("tables.vpmu.required_files", String.join(", ", exact.files())));
    }
    if (set != null && set.gameFolder()) {
      texts.add(Messages.get("tables.vpmu.required_game_folder"));
    }
    if (exact != null && exact.playsFrom() != null) {
      texts.add(Messages.get("tables.vpmu.plays_from", exact.playsFrom()));
    }
    requirementsLabel.setText(String.join("\n", texts));
    requirementsLabel.setVisible(!texts.isEmpty());
    supportPage = set != null ? VpmuRomSets.getSupportPage(set) : null;
    supportLink.setText(supportPage);
    supportLink.setVisible(supportPage != null);
    requirementsBox.setVisible(!texts.isEmpty() || supportPage != null);
  }

  @FXML
  private void onSupportLink() {
    Studio.browse(supportPage);
  }

  private void refreshSource() {
    chooseBtn.setVisible(!remote || uploadRadio.isSelected());
    remoteHint.setVisible(remote);
    remoteHint.setText(Messages.get(uploadRadio.isSelected() ? "tables.vpmu.upload_hint" : "tables.vpmu.remote_hint"));
  }

  /**
   * @return the ids of the uploaded files, null if the ROM can't be created
   */
  @Nullable
  private List<String> upload(@NonNull List<String> paths) {
    List<File> files = paths.stream().map(File::new).toList();
    for (File file : files) {
      if (!file.isFile() || file.length() == 0) {
        WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("tables.vpmu.upload_file_not_found", file.getPath()));
        return null;
      }
    }
    long size = files.stream().mapToLong(File::length).sum();
    if (size > info.getUploadSpace()) {
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("tables.vpmu.upload_no_space",
          FileUtils.readableFileSize(size), FileUtils.readableFileSize(info.getUploadSpace())));
      return null;
    }

    VpmuUploadProgressModel model = new VpmuUploadProgressModel(files);
    ProgressResultModel result = ProgressDialog.createProgressDialog(stage, model);
    if (result.isCancelled()) {
      return null;
    }
    if (model.getError() != null) {
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.upload_failed", model.getError()));
      return null;
    }
    List<String> uploads = model.getUploads();
    return uploads.size() == files.size() ? uploads : null;
  }

  @FXML
  private void onProjectLink() {
    Studio.browse(PROJECT_URL);
  }

  @FXML
  private void onChooseFiles() {
    StudioFileChooser fileChooser = new StudioFileChooser();
    fileChooser.setTitle(Messages.get("tables.vpmu.choose_files"));
    fileChooser.getExtensionFilters().addAll(
        new FileChooser.ExtensionFilter(Messages.get("tables.vpmu.filter_software"), SOFTWARE_FILES),
        new FileChooser.ExtensionFilter(Messages.get("tables.vpmu.filter_all_files"), "*.*"));
    List<File> files = fileChooser.showOpenMultipleDialog(stage);
    if (files != null && !files.isEmpty()) {
      filesText.setText(files.stream().map(File::getAbsolutePath).collect(Collectors.joining("\n")));
    }
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    stage.close();
  }

  @FXML
  private void onCreateClick(ActionEvent e) {
    List<String> keys = keyBox.isVisible() ? List.of(getText(keyText), gameKeyBox.isVisible() ? getText(gameKeyText) : "") : List.of("", "");
    boolean keyMissing = keyBox.isVisible() && (keys.get(0).isEmpty() || (gameKeyBox.isVisible() && keys.get(1).isEmpty()));
    if (keyMissing) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("tables.vpmu.key_missing_confirm"),
          Messages.get("tables.vpmu.key_missing_confirm_hint"), null, Messages.get("tables.vpmu.key_missing_continue"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        (keys.get(0).isEmpty() ? keyText : gameKeyText).requestFocus();
        return;
      }
    }

    // already confirmed for the failed attempt
    if (info.isRomExists() && failedRequest == null) {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("tables.vpmu.replace_confirm", info.getRom()),
          Messages.get("tables.vpmu.replace_confirm_hint"), null, Messages.get("tables.vpmu.replace"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }

    VpmuRomOptions options = new VpmuRomOptions();
    // paths copied from the Windows Explorer are quoted
    List<String> paths = filesText.getText().lines().map(line -> StringUtils.strip(line.strip(), "\"")).filter(line -> !line.isBlank()).distinct().toList();
    boolean upload = remote && uploadRadio.isSelected();
    if (upload) {
      boolean reuse = !keptUploads.isEmpty() && failedRequest != null && failedRequest.paths().equals(paths);
      List<String> uploads = reuse ? keptUploads : upload(paths);
      if (uploads == null) {
        return;
      }
      options.setUploads(uploads);
      if (reuse) {
        // the server deletes them from now on
        keptUploads = List.of();
      }
    }
    else {
      options.setFiles(paths);
    }
    options.setKey(Stream.of(keys.get(0), keys.get(1)).filter(key -> !key.isEmpty()).collect(Collectors.joining("\n")));
    options.setKeepUploadsOnKeyError(true);
    options.setDownload(downloadBox.isVisible() && downloadCheckbox.isSelected());

    VpmuRomRequest request = new VpmuRomRequest(game, options, paths, keys, upload);
    JFXFuture.supplyAsync(() -> {
          try {
            return VpmuSupport.createRom(request);
          }
          catch (Exception ex) {
            throw new IllegalStateException(ex.getMessage(), ex);
          }
        })
        .thenAcceptLater(job -> {
          if (!StringUtils.isEmpty(job.getError())) {
            WidgetFactory.showAlert(stage, Messages.get("common.error"), job.getError());
            return;
          }
          JobPoller.getInstance().setPolling();
          stage.close();
        })
        .onErrorLater(ex -> {
          LOG.error("Failed to start the ROM creation: {}", ex.getMessage(), ex);
          WidgetFactory.showAlert(stage, Messages.get("common.error"), ex.getMessage());
        });
  }

  @NonNull
  private static String getText(@NonNull TextField field) {
    return StringUtils.trimToEmpty(field.getText());
  }

  @Override
  public void onDialogCancel() {
  }
}
