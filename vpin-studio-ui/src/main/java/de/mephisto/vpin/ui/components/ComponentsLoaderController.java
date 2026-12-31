package de.mephisto.vpin.ui.components;

import de.mephisto.vpin.commons.fx.LoadingSpinner;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.components.ComponentActionLogRepresentation;
import de.mephisto.vpin.restclient.components.ComponentInstallation;
import de.mephisto.vpin.restclient.components.ComponentRepresentation;
import de.mephisto.vpin.restclient.components.ComponentType;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.util.ThemeColors;
import javafx.application.Platform;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Group;
import javafx.scene.control.Label;
import javafx.scene.control.ProgressBar;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Arc;
import javafx.scene.shape.ArcType;
import javafx.scene.shape.Circle;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;
import java.util.function.Consumer;

import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Used when the view is opened the first time and for "Check for Updates" of the overview.
 * Checks the components one after the other and shows the state of each one.
 */
public class ComponentsLoaderController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(ComponentsLoaderController.class);

  @FXML
  private VBox root;

  @FXML
  private Label progressLabel;

  @FXML
  private ProgressBar progressBar;

  @FXML
  private VBox rows;

  private final Map<ComponentType, Row> rowsByType = new LinkedHashMap<>();

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    root.managedProperty().bind(root.visibleProperty());

    // same order as the cards of the overview
    List<ComponentType> types = Arrays.stream(ComponentType.getValues(Features))
        .sorted(Comparator.comparingInt(ComponentType::getOrder)).toList();
    for (ComponentType type : types) {
      Row row = new Row(type, rowsByType.size() == types.size() - 1);
      rowsByType.put(type, row);
      rows.getChildren().add(row);
    }
    setFinished(0);
  }

  public void setVisible(boolean visible) {
    root.setVisible(visible);
  }

  /**
   * @param refresh    true to fetch the releases again instead of using the cached ones
   * @param onFinished invoked on the JavaFX thread once all components have been checked, with true if a check failed
   */
  public void load(boolean refresh, @NonNull Consumer<Boolean> onFinished) {
    rowsByType.values().forEach(Row::setWaiting);
    setFinished(0);

    List<ComponentType> types = List.copyOf(rowsByType.keySet());
    JFXFuture.supplyAsync(() -> {
      int finished = 0;
      boolean failed = false;
      for (ComponentType type : types) {
        Platform.runLater(() -> rowsByType.get(type).setRunning());
        CheckResult result = check(type, refresh);
        failed |= result.failed();
        int count = ++finished;
        Platform.runLater(() -> {
          rowsByType.get(type).setResult(result.component());
          setFinished(count);
        });
      }
      return failed;
    }).thenAcceptLater(onFinished);
  }

  /**
   * @param component null if the component could not be read
   */
  private record CheckResult(@Nullable ComponentRepresentation component, boolean failed) {
  }

  /**
   * A failed check must not skip the remaining components.
   */
  @NonNull
  private static CheckResult check(@NonNull ComponentType type, boolean refresh) {
    try {
      ComponentInstallation install = new ComponentInstallation();
      install.setComponent(type);
      install.setReleaseTag("-latest-");
      install.setArtifactName("-latest-");
      install.setTargetFolder("-any-");
      ComponentActionLogRepresentation check = client.getComponentService().check(install, refresh);
      boolean failed = !StringUtils.isEmpty(check.getStatus());
      if (failed) {
        LOG.error("Failed to check component {}: {}", type, check.getStatus());
      }
      EventManager.getInstance().notify3rdPartyVersionUpdate(type);
      // the check does not report unreachable release pages, the component has no latest version then
      return new CheckResult(client.getComponentService().getComponent(type), failed);
    }
    catch (Exception e) {
      LOG.error("Update check of component {} failed: {}", type, e.getMessage(), e);
      return new CheckResult(null, true);
    }
  }

  private void setFinished(int count) {
    progressBar.setProgress((double) count / rowsByType.size());
    progressLabel.setText(Messages.get("components.loader.progress", count, rowsByType.size()));
  }

  /**
   * State icon, name and status text of a component.
   */
  private static class Row extends HBox {
    private final FontIcon icon = new FontIcon();
    private final Group spinner = createSpinner();
    private final Label nameLabel;
    private final Label statusLabel = new Label();

    Row(@NonNull ComponentType type, boolean last) {
      super(10);
      setAlignment(Pos.CENTER_LEFT);
      setPadding(new Insets(8, 0, 8, 0));
      if (!last) {
        getStyleClass().add("sm-divider");
      }

      icon.setIconSize(18);
      StackPane state = new StackPane(icon, spinner);
      state.setMinSize(20, 20);
      state.setMaxSize(20, 20);

      nameLabel = new Label(type.toString());
      nameLabel.setMaxWidth(Double.MAX_VALUE);
      HBox.setHgrow(nameLabel, Priority.ALWAYS);
      getChildren().addAll(state, nameLabel, statusLabel);

      setWaiting();
    }

    void setWaiting() {
      setState("mdi2c-circle-outline", ThemeColors.DISABLED, "sm-hint", Messages.get("components.loader.waiting"), "sm-hint");
    }

    void setRunning() {
      setState(null, null, "sm-text-bold", Messages.get("component.progress.fetch"), "sm-hint");
    }

    void setResult(@Nullable ComponentRepresentation component) {
      String latest = component != null ? component.getLatestReleaseVersion() : null;
      if (StringUtils.isEmpty(latest)) {
        setState("mdi2a-alert-circle-outline", ThemeColors.WARN, "sm-text", Messages.get("components.loader.not_available"), "sm-version-warn");
      }
      else if (component.isUpdateAvailable()) {
        setState("mdi2a-arrow-up-bold-circle-outline", ThemeColors.WARN, "sm-text", Messages.get("components.loader.update", latest), "sm-version-warn");
      }
      else if (ComponentShortSummaryController.toAdditionalUpdatesText(component) != null) {
        setState("mdi2a-arrow-up-bold-circle-outline", ThemeColors.WARN, "sm-text",
            ComponentShortSummaryController.toAdditionalUpdatesText(component), "sm-version-warn");
      }
      else {
        setState("mdi2c-check-circle-outline", ThemeColors.OK, "sm-text", Messages.get("components.loader.latest", latest), "sm-hint");
      }
    }

    /**
     * @param iconLiteral null shows the spinner
     */
    private void setState(@Nullable String iconLiteral, @Nullable String iconColor, String nameStyle, String status, String statusStyle) {
      spinner.setVisible(iconLiteral == null);
      icon.setVisible(iconLiteral != null);
      if (iconLiteral != null) {
        icon.setIconLiteral(iconLiteral);
        ThemeColors.setIconColor(icon, iconColor);
      }
      nameLabel.getStyleClass().setAll("label", nameStyle);
      statusLabel.setText(status);
      statusLabel.getStyleClass().setAll("label", statusStyle);
    }

    private static Group createSpinner() {
      Circle track = new Circle(7);
      track.getStyleClass().add("sm-loading-track");
      Arc arc = new Arc(0, 0, 7, 7, 90, -100);
      arc.setType(ArcType.OPEN);
      arc.getStyleClass().add("sm-loading-arc");
      // the default stroke is too heavy for the small ring, inline to win over the stylesheet
      track.setStyle("-fx-stroke-width: 2;");
      arc.setStyle("-fx-stroke-width: 2;");
      Group group = new Group(track, arc);
      LoadingSpinner.install(group);
      return group;
    }
  }
}
