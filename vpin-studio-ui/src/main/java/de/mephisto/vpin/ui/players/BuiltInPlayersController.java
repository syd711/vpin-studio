package de.mephisto.vpin.ui.players;

import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.connectors.mania.model.Account;
import de.mephisto.vpin.connectors.mania.model.Cabinet;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.mania.ManiaSettings;
import de.mephisto.vpin.restclient.players.PlayerRepresentation;
import de.mephisto.vpin.restclient.preferences.PreferenceChangeListener;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.WaitOverlayController;
import de.mephisto.vpin.ui.util.AvatarFactory;
import de.mephisto.vpin.ui.achievements.AchievementsUI;
import org.kordamp.ikonli.javafx.FontIcon;
import de.mephisto.vpin.ui.util.Dialogs;
import de.mephisto.vpin.ui.players.dialogs.PlayerSaveProgressModel;
import javafx.application.Platform;
import javafx.beans.property.SimpleObjectProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableList;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.input.Clipboard;
import javafx.scene.input.ClipboardContent;
import javafx.scene.input.ContextMenuEvent;
import javafx.scene.layout.HBox;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.ui.events.StudioEventListener;
import javafx.scene.layout.StackPane;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.net.URL;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.*;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class BuiltInPlayersController extends BasePlayersController implements Initializable, PreferenceChangeListener, StudioEventListener {

  private volatile long activePlayerId = -1;

  /** if the VPin Mania accounts (by uuid) of the players exist, null if they are still loading */
  private Map<String, ManiaLink> maniaLinks;

  private record ManiaLink(boolean linked, @Nullable String error) {
  }
  private final static Logger LOG = LoggerFactory.getLogger(BuiltInPlayersController.class);
  private final static double AVATAR_SIZE = 44;

  @FXML
  private Button editBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private TableView<PlayerRepresentation> tableView;

  @FXML
  private TableColumn<PlayerRepresentation, String> nameColumn;

  @FXML
  private TableColumn<PlayerRepresentation, String> initialsColumn;

  @FXML
  private TableColumn<PlayerRepresentation, Label> adminColumn;

  @FXML
  private TableColumn<PlayerRepresentation, Object> avatarColumn;

  @FXML
  private TableColumn<PlayerRepresentation, Label> maniaPlayerColumn;

  @FXML
  private TableColumn<PlayerRepresentation, String> columnCreatedAt;

  @FXML
  private StackPane tableStack;

  @FXML
  private Label playerCountLabel;

  private Parent playersLoadingOverlay;


  private ObservableList<PlayerRepresentation> data;
  private List<PlayerRepresentation> players;
  private PlayersController playersController;

  // Add a public no-args constructor
  public BuiltInPlayersController() {
  }

  @FXML
  private void onReload() {
    reload(tableView.getSelectionModel().getSelectedItem());
  }

  /**
   * @param selection the player to select after the reload
   */
  private void reload(@Nullable PlayerRepresentation selection) {
    this.searchTextField.setDisable(true);

    tableView.getSelectionModel().clearSelection();
    boolean disable = selection == null;
    editBtn.setDisable(disable);
    deleteBtn.setDisable(disable);

    tableView.setVisible(false);
    tableStack.getChildren().add(playersLoadingOverlay);

    new Thread(() -> {
      players = client.getPlayerService().getPlayers();
      PlayerRepresentation active = client.getPlayerService().getActivePlayer();
      activePlayerId = active != null ? active.getId() : -1;

      Platform.runLater(() -> {
        data = FXCollections.observableList(filterPlayers(players));
        tableView.setItems(data);
        tableView.refresh();
        if (data.contains(selection)) {
          tableView.getSelectionModel().select(selection);
          editBtn.setDisable(false);
          deleteBtn.setDisable(false);
        }

        this.searchTextField.setDisable(false);
        playerCountLabel.setText(Messages.get("dialog.players_count", getCount()));

        tableStack.getChildren().remove(playersLoadingOverlay);
        tableView.setVisible(true);

      });
      loadManiaLinks(players);
    }).start();
  }

  /**
   * Requests the accounts from VPin Mania, so this must not run on the FX thread. The players are already shown.
   */
  private void loadManiaLinks(List<PlayerRepresentation> players) {
    if (!Features.MANIA_ENABLED) {
      return;
    }
    Map<String, ManiaLink> links = new HashMap<>();
    for (PlayerRepresentation player : players) {
      String uuid = player.getManiaAccountUuid();
      if (StringUtils.isEmpty(uuid)) {
        continue;
      }
      try {
        links.put(uuid, new ManiaLink(maniaClient.getAccountClient().findAccountByUuid(uuid) != null, null));
      }
      catch (Exception e) {
        LOG.warn("Failed to load the VPin Mania account of {}: {}", player.getName(), e.getMessage());
        links.put(uuid, new ManiaLink(false, String.valueOf(e.getMessage())));
      }
    }
    Platform.runLater(() -> {
      maniaLinks = links;
      tableView.refresh();
    });
  }

  @FXML
  private void onAdd() {
    PlayerRepresentation player = Dialogs.openPlayerDialog(null, client.getPlayerService().getPlayers());
    if (player != null) {
      reload(player);
    }
  }

  @FXML
  private void onEdit() {
    PlayerRepresentation selection = tableView.getSelectionModel().getSelectedItem();
    if (selection != null) {
      PlayerRepresentation player = Dialogs.openPlayerDialog(selection, client.getPlayerService().getPlayers());
      if (player != null) {
        reload(player);
      }
    }
  }

  @FXML
  private void onDelete() {
    PlayerRepresentation selection = tableView.getSelectionModel().getSelectedItem();
    if (selection == null) {
      return;
    }

    if (selection.isAdministrative()) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.default_player_title"),
          Messages.get("players.delete.default_player_text", selection.getName()),
          Messages.get("players.delete.default_player_help"));
      return;
    }

    // null: VPin Mania could not be reached, it is unknown whether the account still exists
    Boolean maniaState = isManiaLinked(selection);
    boolean maniaLinked = Boolean.TRUE.equals(maniaState);
    boolean wovpLinked = !StringUtils.isEmpty(selection.getWovpApiKey());
    if (maniaLinked || wovpLinked) {
      if (!confirmLinkedPlayerDeletion(selection, maniaLinked, wovpLinked)) {
        return;
      }
    }
    else {
      Optional<ButtonType> result = maniaState == null
          ? WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_player", selection.getName()),
              Messages.get("players.delete.mania_unreachable"), Messages.get("players.delete.mania_unreachable_help"))
          : WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_player", selection.getName()));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
    }

    // the online account goes first: if that fails, the player is kept, so the deletion can be retried
    if (maniaLinked && !deleteManiaAccount(selection)) {
      return;
    }

    try {
      client.getPlayerService().deletePlayer(selection);
    }
    catch (Exception e) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.failed"), e.getMessage());
      onReload();
      return;
    }
    EventManager.getInstance().notifyPlayersChanged();
    tableView.getSelectionModel().clearSelection();
    onReload();
  }

  /**
   * A stored account uuid alone does not make a player linked: the account may have been deleted on VPin Mania
   * (the table and the Mania preferences show such a player as not linked).
   *
   * @return null if VPin Mania can not be reached: the account deletion could not succeed either, so only the local
   * player can be deleted (the user is told that a still existing online account is kept)
   */
  private Boolean isManiaLinked(PlayerRepresentation player) {
    String uuid = player.getManiaAccountUuid();
    if (!Features.MANIA_ENABLED || StringUtils.isEmpty(uuid)) {
      return false;
    }
    try {
      boolean linked = PlayerSaveProgressModel.findManiaAccount(uuid) != null;
      if (!linked) {
        LOG.info("VPin Mania account {} of {} does not exist anymore, the player is not linked.", uuid, player.getName());
      }
      return linked;
    }
    catch (Exception e) {
      LOG.warn("Failed to load VPin Mania account {} of {}: {}", uuid, player.getName(), e.getMessage());
      return null;
    }
  }

  /**
   * Deletes the VPin Mania account of the player, together with its highscores and achievements.
   *
   * @return true if the account was deleted or does not exist anymore
   */
  private boolean deleteManiaAccount(PlayerRepresentation player) {
    String uuid = player.getManiaAccountUuid();
    try {
      Cabinet cabinet = maniaClient.getCabinetClient().getDefaultCabinetCached();
      if (cabinet == null) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.mania_failed"),
            Messages.get("players.player_edit.mania_no_cabinet"));
        return false;
      }

      Account account = PlayerSaveProgressModel.findManiaAccount(uuid);
      if (account == null) {
        LOG.info("VPin Mania account {} of {} does not exist anymore.", uuid, player.getName());
        return true;
      }
      if (!maniaClient.getAccountClient().deleteAccount(cabinet.getId(), account.getId())) {
        WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.mania_failed"),
            Messages.get("players.delete.mania_failed_help"));
        return false;
      }
      LOG.info("Deleted VPin Mania account {} of {}", uuid, player.getName());
      return true;
    }
    catch (Exception e) {
      LOG.error("Failed to delete VPin Mania account {} of {}: {}", uuid, player.getName(), e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.mania_failed"), e.getMessage(),
          Messages.get("players.delete.mania_failed_help"));
      return false;
    }
  }

  /**
   * A player that is linked to online accounts must be confirmed by entering the player's initials.
   */
  private boolean confirmLinkedPlayerDeletion(PlayerRepresentation player, boolean maniaLinked, boolean wovpLinked) {
    String expected = StringUtils.isEmpty(player.getInitials()) ? player.getName() : player.getInitials();
    List<String> links = new ArrayList<>();
    if (maniaLinked) {
      links.add(Messages.get("players.delete.linked_mania"));
    }
    if (wovpLinked) {
      links.add(Messages.get("players.delete.linked_wovp"));
    }

    String input = WidgetFactory.showInputDialog(Studio.stage, Messages.get("players.delete.title"),
        Messages.get("msg.delete_player", player.getName()), String.join("\n", links),
        Messages.get("players.delete.enter_initials", expected), "");
    if (input == null) {
      return false;
    }
    if (!input.trim().equalsIgnoreCase(expected.trim())) {
      WidgetFactory.showAlert(Studio.stage, Messages.get("players.delete.initials_mismatch", input.trim(), expected));
      return false;
    }
    return true;
  }

  public void setPlayersController(PlayersController playersController) {
    this.playersController = playersController;
  }

  private void updateSelection(Optional<PlayerRepresentation> player) {
    playersController.updateSelection(player);
  }

  private List<PlayerRepresentation> filterPlayers(List<PlayerRepresentation> players) {
    List<PlayerRepresentation> filtered = new ArrayList<>();
    String filterValue = searchTextField.textProperty().getValue();
    if (filterValue == null) {
      filterValue = "";
    }

    for (PlayerRepresentation player : players) {
      if (player.getName() == null || player.getInitials() == null) {
        continue;
      }

      if (player.getName().toLowerCase().contains(filterValue.toLowerCase()) || player.getInitials().toLowerCase().contains(filterValue.toLowerCase())) {
        filtered.add(player);
      }
    }
    return filtered;
  }

  public Optional<PlayerRepresentation> getSelection() {
    PlayerRepresentation selection = tableView.getSelectionModel().getSelectedItem();
    if (selection != null) {
      return Optional.of(selection);
    }
    return Optional.empty();
  }

  public int getCount() {
    return this.players != null ? this.players.size() : 0;
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    super.initialize();
    NavigationController.setBreadCrumb(Arrays.asList(Messages.get("navigation.players"), Messages.get("navigation.build_in_players")));
    tableView.setPlaceholder(new Label(Messages.get("players.builtin_users.no_players_placeholder")));


    try {
      FXMLLoader loader = new FXMLLoader(WaitOverlayController.class.getResource("overlay-wait.fxml"));
      loader.setResources(Messages.getBundle());
      playersLoadingOverlay = loader.load();
      WaitOverlayController ctrl = loader.getController();
      ctrl.setLoadingMessage(Messages.get("players.builtin_users.loading_players"));
    }
    catch (IOException e) {
      LOG.error("Failed to load loading overlay: " + e.getMessage());
    }

    maniaPlayerColumn.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      if (!StringUtils.isEmpty(value.getManiaAccountUuid()) && Features.MANIA_ENABLED) {
        ManiaLink link = maniaLinks != null ? maniaLinks.get(value.getManiaAccountUuid()) : null;
        if (link == null) {
          Label label = new Label("…");
          label.getStyleClass().add("sm-hint");
          return new SimpleObjectProperty<>(label);
        }
        if (link.error() != null) {
          Label label = pill(Messages.get("players.builtin_users.link_error"), "sm-pill-error", "mdi2a-alert-circle-outline");
          label.setTooltip(new Tooltip(link.error()));
          return new SimpleObjectProperty<>(label);
        }
        if (link.linked()) {
          return new SimpleObjectProperty<>(pill(Messages.get("players.builtin_users.linked"), "sm-pill-ok", "mdi2c-check"));
        }
      }
      Label label = new Label(Messages.get("players.builtin_users.not_linked"));
      label.getStyleClass().add("sm-hint");
      return new SimpleObjectProperty<>(label);
    });

    adminColumn.setVisible(true);
    adminColumn.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      // the active player is only shown if there is something to switch
      boolean active = players != null && players.size() > 1 && value.getId() == activePlayerId;
      if (value.isAdministrative() || active) {
        HBox pills = new HBox(4);
        if (value.isAdministrative()) {
          pills.getChildren().add(pill(Messages.get("players.builtin_users.default"), "sm-pill-ok", "mdi2c-check"));
        }
        if (active) {
          pills.getChildren().add(pill(Messages.get("players.builtin_users.active"), "sm-pill-info", "mdi2g-gamepad-variant-outline"));
        }
        return new SimpleObjectProperty<>(new Label("", pills));
      }
      Label label = new Label("—");
      label.getStyleClass().add("sm-hint");
      return new SimpleObjectProperty<>(label);
    });

    nameColumn.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      return new SimpleObjectProperty<>(value.getName());
    });

    avatarColumn.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      if (value.getAvatar() == null) {
        return new SimpleObjectProperty<>(AchievementsUI.initials(value.getInitials(), AVATAR_SIZE));
      }

      return new SimpleObjectProperty<>(AvatarFactory.create(client.getAssetService().getAsset(AssetType.AVATAR, value.getAvatar().getUuid()), AVATAR_SIZE));
    });

    initialsColumn.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      if (!StringUtils.isEmpty(value.getDuplicatePlayerName())) {
        Label label = pill(value.getInitials(), "sm-pill-error", "mdi2a-alert-circle-outline");
        label.setTooltip(new Tooltip(Messages.get("players.players.duplicate_initials")));
        return new SimpleObjectProperty(label);
      }

      if (StringUtils.isEmpty(value.getInitials())) {
        return new SimpleObjectProperty(WidgetFactory.createExclamationIcon());
      }
      return new SimpleObjectProperty(value.getInitials().toUpperCase());
    });

    columnCreatedAt.setCellValueFactory(cellData -> {
      PlayerRepresentation value = cellData.getValue();
      return new SimpleObjectProperty(DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM).format(value.getCreatedAt().atZone(ZoneId.systemDefault())));
    });

    editBtn.setDisable(true);
    deleteBtn.setDisable(true);

    tableView.getSelectionModel().selectedItemProperty().addListener((obs, oldSelection, newSelection) -> {
      boolean disable = newSelection == null;
      editBtn.setDisable(disable);
      deleteBtn.setDisable(disable);

      if (oldSelection == null || !oldSelection.equals(newSelection)) {
        updateSelection(Optional.ofNullable(newSelection));
      }
    });


    tableView.setRowFactory(tv -> {
      TableRow<PlayerRepresentation> row = new TableRow<>();
      row.setOnMouseClicked(event -> {
        if (event.getClickCount() == 2 && (!row.isEmpty())) {
          onEdit();
        }
      });
      final ContextMenu menu = new ContextMenu();
      // filled in the capturing phase: ContextMenu#show ignores menus without items, so it must be populated before the row's own handler shows it
      row.addEventFilter(ContextMenuEvent.CONTEXT_MENU_REQUESTED, event -> refreshContextMenu(menu, row.getItem()));
      row.emptyProperty().addListener((obs, wasEmpty, isNowEmpty) -> row.setContextMenu(isNowEmpty ? null : menu));
      return row;
    });

    searchTextField.textProperty().addListener((observableValue, s, filterValue) -> {
      tableView.getSelectionModel().clearSelection();

      List<PlayerRepresentation> filtered = filterPlayers(this.players);
      tableView.setItems(FXCollections.observableList(filtered));
    });

    client.getPreferenceService().addListener(this);
    EventManager.getInstance().addListener(this);

    preferencesChanged(PreferenceNames.MANIA_SETTINGS, null);
    this.onReload();
  }

  @Override
  public void preferencesChanged(String key, Object value) {
    maniaPlayerColumn.setVisible(Features.MANIA_ENABLED);

    if (PreferenceNames.MANIA_SETTINGS.equals(key)) {
      ManiaSettings settings = client.getPreferenceService().getJsonPreference(PreferenceNames.MANIA_SETTINGS, ManiaSettings.class);

      if (Features.MANIA_ENABLED) {
        maniaPlayerColumn.setVisible(!StringUtils.isEmpty(settings.getCabinetUuid()));
      }
    }
  }

  private void refreshContextMenu(ContextMenu ctxMenu, @Nullable PlayerRepresentation player) {
    ctxMenu.getItems().clear();
    if (player == null) {
      return;
    }

    MenuItem editItem = new MenuItem(Messages.get("players.builtin_users.context_menu.edit"));
    editItem.setGraphic(WidgetFactory.createIcon("mdi2p-pencil-outline"));
    editItem.setOnAction(e -> onEdit());
    ctxMenu.getItems().add(editItem);

    MenuItem addItem = new MenuItem(Messages.get("players.builtin_users.context_menu.add"));
    addItem.setGraphic(WidgetFactory.createIcon("mdi2p-plus"));
    addItem.setOnAction(e -> onAdd());
    ctxMenu.getItems().add(addItem);

    if (players != null && players.size() > 1) {
      MenuItem activeItem = new MenuItem(Messages.get("players.builtin_users.context_menu.make_active"));
      activeItem.setGraphic(WidgetFactory.createIcon("mdi2g-gamepad-variant-outline"));
      activeItem.setDisable(player.getId() == activePlayerId);
      activeItem.setOnAction(e -> makeActive(player));
      ctxMenu.getItems().add(activeItem);
    }

    ctxMenu.getItems().add(new SeparatorMenuItem());

    MenuItem copyInitialsItem = new MenuItem(Messages.get("players.builtin_users.context_menu.copy_initials"));
    copyInitialsItem.setGraphic(WidgetFactory.createIcon("mdi2c-content-copy"));
    copyInitialsItem.setDisable(StringUtils.isEmpty(player.getInitials()));
    copyInitialsItem.setOnAction(e -> {
      ClipboardContent content = new ClipboardContent();
      content.putString(player.getInitials().toUpperCase());
      Clipboard.getSystemClipboard().setContent(content);
    });
    ctxMenu.getItems().add(copyInitialsItem);

    ctxMenu.getItems().add(new SeparatorMenuItem());

    MenuItem deleteItem = new MenuItem(Messages.get("players.builtin_users.context_menu.delete"));
    deleteItem.setGraphic(WidgetFactory.createIcon("mdi2d-delete-outline"));
    deleteItem.setOnAction(e -> onDelete());
    ctxMenu.getItems().add(deleteItem);
  }

  private void makeActive(PlayerRepresentation player) {
    JFXFuture.supplyAsync(() -> client.getPlayerService().setActivePlayer(player.getId()))
        .thenAcceptLater(active -> {
          activePlayerId = active != null ? active.getId() : -1;
          tableView.refresh();
          EventManager.getInstance().notifyActivePlayerChanged(active);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to switch the active player: {}", e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("header_resizeable.active_player_switch_failed"), e.getMessage());
        });
  }

  @Override
  public void activePlayerChanged(@Nullable PlayerRepresentation activePlayer) {
    long id = activePlayer != null ? activePlayer.getId() : -1;
    if (id != activePlayerId) {
      activePlayerId = id;
      tableView.refresh();
    }
  }

  private static Label pill(String text, String variant, String iconLiteral) {
    Label label = new Label(text);
    label.getStyleClass().addAll("sm-pill", variant);
    FontIcon icon = new FontIcon(iconLiteral);
    icon.setIconSize(12);
    icon.getStyleClass().add(variant.equals("sm-pill-ok") ? "c-icon-ok" : variant.equals("sm-pill-info") ? "c-icon-info" : "c-icon-error");
    label.setGraphic(icon);
    return label;
  }

  @Override
  public void onViewActivated(@Nullable NavigationOptions options) {

  }
}
