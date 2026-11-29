package de.mephisto.vpin.commons.fx.widgets;

import de.mephisto.vpin.commons.fx.ServerFX;
import de.mephisto.vpin.commons.utils.CommonImageUtil;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.players.RankedPlayerRepresentation;
import de.mephisto.vpin.restclient.preferences.OverlaySettings;
import de.mephisto.vpin.restclient.system.MonitorInfo;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.ResourceBundle;

import static de.mephisto.vpin.commons.fx.ServerFX.client;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class WidgetPlayerRankController extends WidgetController implements Initializable {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private BorderPane root;

  @FXML
  private TableView<RankedPlayerRepresentation> tableView;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnRank;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnPoints;

  @FXML
  private TableColumn<RankedPlayerRepresentation, HBox> columnName;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnFirst;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnSecond;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnThird;

  @FXML
  private TableColumn<RankedPlayerRepresentation, Label> columnComps;

  @FXML
  private StackPane tableStack;

  private final Map<RankedPlayerRepresentation, Image> avatars = new IdentityHashMap<>();

  /** compact Studio look (Achievements overview) instead of the big overlay look */
  private boolean studioStyle = false;

  // Add a public no-args constructor
  public WidgetPlayerRankController() {
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    tableView.setPlaceholder(new Label("                     " + Messages.get("widgets.widget_player_rank.no_players_placeholder")));

    columnRank.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, fontSize());
      Label label = new Label("#" + value.getRank());
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

    columnPoints.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.BOLD, fontSize());
      Label label = new Label(String.valueOf(value.getPoints()));
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

    columnName.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      HBox hBox = new HBox();

      Image image = new Image(ServerFX.class.getResourceAsStream("avatar-blank.png"));
      ImageView view = new ImageView(image);

      view.setPreserveRatio(true);
      int avatarSize = studioStyle ? 32 : 50;
      view.setFitWidth(avatarSize);
      view.setFitHeight(avatarSize);

      hBox.setAlignment(Pos.CENTER_LEFT);
      hBox.getChildren().add(view);
      hBox.setSpacing(6);

      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.NORMAL, fontSize());
      Label label = new Label(value.getName());
      label.setFont(defaultFont);
      hBox.getChildren().add(label);

      //avatars are loaded once per refresh, a cell value factory runs on every layout pass
      Image avatar = avatars.get(value);
      if (avatar != null) {
        view.setImage(avatar);
        CommonImageUtil.setClippedImage(view, (int) (image.getWidth() / 2));
      }
      return new SimpleObjectProperty<>(hBox);
    });

    OverlaySettings overlaySettings = ServerFX.client.getJsonPreference(PreferenceNames.OVERLAY_SETTINGS, OverlaySettings.class);
    MonitorInfo screenBounds = ServerFX.client.getSystemService().getScreenInfo(overlaySettings.getOverlayScreenId());
    columnName.setPrefWidth(260);
    if(screenBounds != null) {
      if (screenBounds.getWidth() < 2600) {
        columnName.setPrefWidth(280);
      }
      if (screenBounds.getWidth() < 2000) {
        columnName.setPrefWidth(260);
      }
    }

    columnFirst.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.NORMAL, fontSize());
      Label label = new Label(String.valueOf(value.getFirst()));
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

    columnSecond.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.NORMAL, fontSize());
      Label label = new Label(String.valueOf(value.getSecond()));
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

    columnThird.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.NORMAL, fontSize());
      Label label = new Label(String.valueOf(value.getThird()));
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

    columnComps.setCellValueFactory(cellData -> {
      RankedPlayerRepresentation value = cellData.getValue();
      Font defaultFont = Font.font(Font.getDefault().getFamily(), FontWeight.NORMAL, fontSize());
      Label label = new Label(String.valueOf(value.getCompetitionsWon()));
      label.setFont(defaultFont);
      return new SimpleObjectProperty<>(label);
    });

  }

  private int fontSize() {
    return studioStyle ? 14 : 18;
  }

  /**
   * Switches to the compact Studio look: drops the overlay stylesheet and the inline table styling so that the
   * table gets the common flat table look of the Studio (stylesheet-tableview.css), smaller fonts, avatars and medals.
   */
  public void useStudioStyle() {
    this.studioStyle = true;
    root.getStylesheets().clear();
    root.getStyleClass().remove("subpanel");
    tableView.setStyle(null);
    tableView.getStyleClass().remove("base-component");
    tableView.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_ALL_COLUMNS);
    columnName.setPrefWidth(220);
    for (TableColumn<RankedPlayerRepresentation, ?> column : List.of(columnRank, columnPoints, columnFirst, columnSecond, columnThird, columnComps)) {
      // fixed width, only the name column grows with the tile
      column.setMinWidth(56);
      column.setPrefWidth(56);
      column.setMaxWidth(56);
      if (column.getGraphic() instanceof ImageView medal) {
        medal.setFitWidth(20);
        medal.setFitHeight(20);
      }
    }
    tableView.refresh();
  }

  public void refresh() {
    Thread thread = new Thread(() -> {
      try {
        List<RankedPlayerRepresentation> rankedPlayers = client.getPlayerService().getRankedPlayers();
        Map<RankedPlayerRepresentation, Image> loaded = new IdentityHashMap<>();
        for (RankedPlayerRepresentation player : rankedPlayers) {
          Image avatar = loadAvatar(player);
          if (avatar != null) {
            loaded.put(player, avatar);
          }
        }

        Platform.runLater(() -> {
          avatars.clear();
          avatars.putAll(loaded);
          tableView.setItems(FXCollections.observableList(rankedPlayers));
        });
      }
      catch (Exception e) {
        LOG.error("Failed to load player ranking: {}", e.getMessage(), e);
      }
    }, "Player Ranking");
    thread.setDaemon(true);
    thread.start();
  }

  private Image loadAvatar(RankedPlayerRepresentation player) {
    try {
      InputStream in = null;
      if (!StringUtils.isEmpty(player.getAvatarUrl())) {
        in = client.getCachedUrlImage(player.getAvatarUrl());
      }
      else if (player.getAvatarUuid() != null) {
        ByteArrayInputStream asset = client.getAssetService().getAsset(AssetType.AVATAR, player.getAvatarUuid());
        if (asset != null) {
          in = asset;
        }
      }
      return in != null ? new Image(in) : null;
    }
    catch (Exception e) {
      LOG.warn("Failed to load avatar of {}: {}", player.getName(), e.getMessage());
      return null;
    }
  }
}
