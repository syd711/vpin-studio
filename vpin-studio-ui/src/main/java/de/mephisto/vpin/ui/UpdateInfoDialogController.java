package de.mephisto.vpin.ui;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.commons.utils.runtime.RuntimeUpdater;
import de.mephisto.vpin.ui.releasenotes.ReleaseNotesHtml;
import de.mephisto.vpin.ui.releasenotes.PixelAlignedPane;
import de.mephisto.vpin.ui.releasenotes.ReleaseNotesParser;
import de.mephisto.vpin.ui.releasenotes.ReleaseNotesVersion;
import de.mephisto.vpin.ui.util.Dialogs;
import javafx.application.Platform;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.Hyperlink;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.web.WebEngine;
import javafx.scene.web.WebView;
import javafx.stage.Stage;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URI;
import java.net.URL;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.ResourceBundle;

/**
 * The release notes dialog: the versions of RELEASE_NOTES.md (loaded from the GitHub tag of a version) on the left,
 * the notes of the selected version on the right, rendered by {@link ReleaseNotesHtml}.
 * Opened after an update for the installed version and before an update for the available one ({@link #setData}).
 */
public class UpdateInfoDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(UpdateInfoDialogController.class);

  private static final String RELEASE_NOTES_URL = "https://raw.githubusercontent.com/syd711/vpin-studio/%s/RELEASE_NOTES.md";

  @FXML
  private Label versionsCaption;

  @FXML
  private VBox versionList;

  @FXML
  private StackPane contentStack;

  @FXML
  private Button updateBtn;

  @FXML
  private Button cancelBtn;

  @FXML
  private Hyperlink kofiLink;

  private WebView webview;
  private WebEngine webEngine;

  private final List<HBox> versionRows = new ArrayList<>();
  private List<ReleaseNotesVersion> versions = List.of();

  /** the version shown after an update, or the one that can be installed */
  private String version;
  /** the version of the server, null while unknown */
  @Nullable
  private String installedVersion;
  /** true when the dialog offers an update to {@link #version} */
  private boolean updateMode;

  @FXML
  private void onCancelClick(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onUpdate(ActionEvent e) {
    Platform.runLater(Dialogs::openUpdateDialog);
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onKofiLink() {
    Studio.browse("https://ko-fi.com/syd711");
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    updateBtn.managedProperty().bindBidirectional(updateBtn.visibleProperty());
    updateBtn.setVisible(false);
    versionsCaption.setText(Messages.get("release_notes.versions").toUpperCase(Messages.getLocale()));

    webview = new WebView();
    webview.setContextMenuEnabled(false);
    webEngine = webview.getEngine();
    // links and images of the notes open in the browser, see ReleaseNotesHtml
    webEngine.setOnStatusChanged(event -> {
      String data = event.getData();
      if (data != null && data.startsWith(ReleaseNotesHtml.OPEN_PREFIX)) {
        Studio.browse(data.substring(ReleaseNotesHtml.OPEN_PREFIX.length()));
      }
    });
    contentStack.getChildren().add(new PixelAlignedPane(webview));

    ImageView kofi = new ImageView(new Image(Studio.class.getResourceAsStream("ko-fi.png")));
    kofi.setPreserveRatio(true);
    kofi.setFitHeight(28);
    kofiLink.setGraphic(kofi);
    showMessage(Messages.get("release_notes.loading"));
  }

  /**
   * Shows the notes of the installed version (after an update or from the help menu).
   */
  public void showInstalled(String version) {
    this.version = version;
    this.installedVersion = version;
    this.updateMode = false;
    load();
  }

  /**
   * Shows the notes of an available update, with the "Update to …" button.
   */
  public void setData(Stage dialogStage, String version) {
    this.version = version;
    this.installedVersion = Studio.client.getSystemService().getVersion();
    this.updateMode = true;

    updateBtn.setText(Messages.get("release_notes.update_to", version));
    updateBtn.setVisible(true);
    cancelBtn.setText(Messages.get("release_notes.later"));
    load();

    Platform.runLater(() -> {
      double height = Studio.stage.heightProperty().get();
      if (height < dialogStage.getHeight()) {
        dialogStage.setHeight(height - 20);
      }
    });
  }

  private void load() {
    String loadVersion = version;
    Thread thread = new Thread(() -> {
      List<ReleaseNotesVersion> result = List.of();
      try {
        String markdown = download(String.format(RELEASE_NOTES_URL, loadVersion));
        result = ReleaseNotesParser.parse(markdown, loadVersion);
      }
      catch (Exception e) {
        LOG.error("Failed to load the release notes of {}: {}", loadVersion, e.getMessage());
      }
      List<ReleaseNotesVersion> loaded = result;
      Platform.runLater(() -> showVersions(loaded));
    }, "Release Notes Loader");
    thread.setDaemon(true);
    thread.start();
  }

  private static String download(String downloadUrl) throws Exception {
    try (HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).followRedirects(HttpClient.Redirect.NORMAL).build()) {
      HttpRequest request = HttpRequest.newBuilder(URI.create(downloadUrl)).timeout(Duration.ofSeconds(10)).GET().build();
      HttpResponse<byte[]> response = client.send(request, HttpResponse.BodyHandlers.ofByteArray());
      if (response.statusCode() != 200) {
        throw new IllegalStateException("HTTP " + response.statusCode());
      }
      LOG.info("Downloaded {}", downloadUrl);
      return new String(response.body(), StandardCharsets.UTF_8);
    }
  }

  private void showVersions(List<ReleaseNotesVersion> loaded) {
    this.versions = loaded;
    versionRows.clear();
    versionList.getChildren().clear();
    if (loaded.isEmpty()) {
      showMessage(Messages.get("dialog.failed_to_load_release_notes"));
      return;
    }

    for (ReleaseNotesVersion notes : loaded) {
      HBox row = createVersionRow(notes);
      versionRows.add(row);
      versionList.getChildren().add(row);
    }
    select(0);
  }

  private HBox createVersionRow(ReleaseNotesVersion notes) {
    Label name = new Label(notes.getVersion());
    name.getStyleClass().add("sm-title");
    Label subtitle = new Label(versionSubtitle(notes));
    subtitle.getStyleClass().add("sm-small");
    subtitle.setManaged(!subtitle.getText().isEmpty());
    subtitle.setVisible(!subtitle.getText().isEmpty());

    VBox texts = new VBox(2, name, subtitle);
    Pane spacer = new Pane();
    HBox.setHgrow(spacer, Priority.ALWAYS);
    HBox row = new HBox(8, texts, spacer);
    row.setAlignment(Pos.CENTER_LEFT);
    row.getStyleClass().add("release-notes-version");

    if (isNewer(notes)) {
      Label pill = new Label(Messages.get("release_notes.new"));
      pill.getStyleClass().addAll("sm-pill", "sm-pill-accent");
      row.getChildren().add(pill);
    }

    row.setOnMouseClicked(e -> select(versionRows.indexOf(row)));
    return row;
  }

  private void select(int index) {
    if (index < 0 || index >= versions.size()) {
      return;
    }
    for (int i = 0; i < versionRows.size(); i++) {
      HBox row = versionRows.get(i);
      row.getStyleClass().remove("release-notes-version-selected");
      if (i == index) {
        row.getStyleClass().add("release-notes-version-selected");
      }
    }

    ReleaseNotesVersion notes = versions.get(index);
    boolean available = updateMode && isNewer(notes) && index == 0;
    ReleaseNotesHtml.Labels labels = new ReleaseNotesHtml.Labels(
        "VPin Studio " + notes.getVersion(),
        versionStatus(notes, index),
        summary(notes),
        available,
        Messages.get("release_notes.section.improvements"),
        Messages.get("release_notes.section.fixes"));
    webEngine.loadContent(ReleaseNotesHtml.render(notes, labels, ReleaseNotesHtml.Style.current()));
  }

  private void showMessage(String text) {
    webEngine.loadContent(ReleaseNotesHtml.message(text, ReleaseNotesHtml.Style.current()));
  }

  private boolean isNewer(ReleaseNotesVersion notes) {
    return updateMode && installedVersion != null && RuntimeUpdater.compareVersions(notes.getVersion(), installedVersion) > 0;
  }

  private boolean isInstalled(ReleaseNotesVersion notes) {
    return installedVersion != null && RuntimeUpdater.compareVersions(notes.getVersion(), installedVersion) == 0;
  }

  private String versionSubtitle(ReleaseNotesVersion notes) {
    if (isNewer(notes)) {
      return versions.indexOf(notes) == 0 ? Messages.get("release_notes.version.update") : Messages.get("release_notes.version.included");
    }
    if (isInstalled(notes)) {
      return Messages.get("release_notes.version.installed");
    }
    String highlight = notes.getHighlight();
    if (highlight != null) {
      return highlight;
    }
    String summary = summary(notes);
    return summary != null ? summary : "";
  }

  @Nullable
  private String versionStatus(ReleaseNotesVersion notes, int index) {
    if (isNewer(notes)) {
      return index == 0 ? Messages.get("release_notes.status.update") : Messages.get("release_notes.status.included", version);
    }
    if (isInstalled(notes)) {
      return Messages.get("release_notes.status.installed");
    }
    return Messages.get("release_notes.status.previous");
  }

  @Nullable
  private static String summary(ReleaseNotesVersion notes) {
    List<String> parts = new ArrayList<>();
    int improvements = notes.getImprovementCount();
    int fixes = notes.getFixCount();
    if (improvements > 0) {
      parts.add(improvements == 1 ? Messages.get("release_notes.improvement") : Messages.get("release_notes.improvements", improvements));
    }
    if (fixes > 0) {
      parts.add(fixes == 1 ? Messages.get("release_notes.fix") : Messages.get("release_notes.fixes", fixes));
    }
    return parts.isEmpty() ? null : String.join(" · ", parts);
  }

  @Override
  public void onDialogCancel() {
  }
}
