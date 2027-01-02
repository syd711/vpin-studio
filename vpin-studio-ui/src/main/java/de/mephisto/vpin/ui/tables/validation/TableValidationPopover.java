package de.mephisto.vpin.ui.tables.validation;

import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.frontend.FrontendPlayerDisplay;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.validation.GameValidationCode;
import de.mephisto.vpin.restclient.validation.ValidationState;
import de.mephisto.vpin.restclient.validation.Vpx109Issue;
import de.mephisto.vpin.ui.backglassmanager.dialogs.BackglassManagerDialogs;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.NavigationItem;
import de.mephisto.vpin.ui.NavigationOptions;
import de.mephisto.vpin.ui.PreferencesController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.MediaSupport;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.tables.VpmuSupport;
import de.mephisto.vpin.ui.tables.TableOverviewController;
import de.mephisto.vpin.ui.tables.TablesSidebarController;
import de.mephisto.vpin.ui.tables.TablesSidebarController.Section;
import de.mephisto.vpin.ui.tables.vbsedit.VBSManager;
import de.mephisto.vpin.ui.util.DismissalUtil;
import de.mephisto.vpin.ui.util.LocalizedValidation;
import javafx.animation.FadeTransition;
import javafx.animation.Interpolator;
import javafx.animation.Transition;
import javafx.event.EventHandler;
import javafx.scene.Cursor;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.geometry.Rectangle2D;
import javafx.scene.Node;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tooltip;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.scene.shape.Rectangle;
import javafx.stage.Screen;
import javafx.stage.WindowEvent;
import javafx.util.Duration;
import org.controlsfx.control.PopOver;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.net.URL;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import static de.mephisto.vpin.restclient.validation.GameValidationCode.*;
import static de.mephisto.vpin.ui.Studio.Features;
import static de.mephisto.vpin.ui.Studio.client;

/**
 * Popover of the status column of the table overview: lists all open validation issues of a table, each with a help
 * text and the actions that fix it. Built only when the status icon is clicked, never per table row.
 * The screen asset issues are grouped into one entry.
 */
public class TableValidationPopover {
  private final static Logger LOG = LoggerFactory.getLogger(TableValidationPopover.class);

  private static final double WIDTH = 500;
  /**
   * Smallest height of the issue list, even if there is less space on the screen (at the default font size)
   */
  private static final double MIN_LIST_HEIGHT = 200;
  /**
   * Height of everything around the list: header, paddings, spacing (at the default font size), and the
   * distance kept to the screen edge
   */
  private static final double CHROME_HEIGHT = 130;
  private static final double SCREEN_MARGIN = 24;
  private static final double ENTRY_SPACING = 8;
  /**
   * How far the arrow reaches into the owner, the default of PopOver#show(Node)
   */
  private static final double OWNER_OVERLAP = 4;
  private static final Duration FADE_DURATION = Duration.millis(150);
  private static final Duration COLLAPSE_DURATION = Duration.millis(200);

  /**
   * Only one popover is open at a time
   */
  @Nullable
  private static PopOver openPopOver;

  private final TableOverviewController overviewController;
  private final GameRepresentation game;
  private final PopOver popOver;
  private final VBox content;
  private final VBox entries;
  private final ScrollPane scrollPane;
  /**
   * The screens the media recorder can record, loaded with the validations
   */
  private List<VPinScreen> recordingScreens = List.of();
  private final Label countLabel;
  /**
   * The popover sits above its owner or ends at it: its bottom edge must not move if its height changes
   */
  private boolean growsUpwards;
  /**
   * Height of the content the popover is currently positioned for
   */
  private double contentHeight;

  private TableValidationPopover(@NonNull TableOverviewController overviewController, @NonNull GameRepresentation game) {
    this.overviewController = overviewController;
    this.game = game;

    double width = WidgetFactory.scaleToFontSize(WIDTH);

    Label caption = new Label(Messages.get("validation.popover.caption").toUpperCase());
    caption.getStyleClass().add("sm-caption");
    Label title = new Label(game.getGameDisplayName());
    title.getStyleClass().add("sm-title");
    title.setWrapText(true);
    countLabel = new Label();
    countLabel.getStyleClass().add("sm-small");
    VBox titleBox = new VBox(2, caption, title, countLabel);
    HBox.setHgrow(titleBox, Priority.ALWAYS);

    Button dismissAllBtn = new Button(Messages.get("dialog.dismiss_all") + "…");
    dismissAllBtn.getStyleClass().addAll("sm-button", "sm-button-small");
    // the title next to it wraps instead, the button keeps its full text
    dismissAllBtn.setMinWidth(Region.USE_PREF_SIZE);
    dismissAllBtn.setTooltip(new Tooltip(Messages.get("validation.popover.dismiss_all_tooltip")));
    dismissAllBtn.setOnAction(e -> {
      hide();
      TableDialogs.openDismissAllDialog(game);
    });
    HBox header = new HBox(12, titleBox, dismissAllBtn);
    header.setAlignment(Pos.TOP_LEFT);

    entries = new VBox(ENTRY_SPACING);

    // the horizontal padding of sm-popover-content (16 + 16)
    double listWidth = width - 32;
    scrollPane = new ScrollPane(entries) {
      /**
       * The default asks the content for its height without a width: the wrapped texts of the alerts are measured
       * as single lines then and the list gets far too short. Measure them at the width the list has.
       */
      @Override
      protected double computePrefHeight(double w) {
        double contentWidth = getWidth() > 0 ? getWidth() - snappedLeftInset() - snappedRightInset() : listWidth;
        return snappedTopInset() + entries.prefHeight(contentWidth) + snappedBottomInset();
      }
    };
    scrollPane.getStyleClass().add("sm-transparent-scroll");
    scrollPane.setFitToWidth(true);
    scrollPane.setHbarPolicy(ScrollPane.ScrollBarPolicy.NEVER);

    content = new VBox(header, scrollPane);
    content.getStyleClass().add("sm-popover-content");
    content.setPrefWidth(width);
    content.setMaxWidth(width);

    popOver = new PopOver(content);
    popOver.setDetachable(false);
    popOver.setAutoHide(true);
    popOver.setHideOnEscape(true);
    popOver.setHeaderAlwaysVisible(false);
    popOver.setCornerRadius(6);
    popOver.setArrowSize(8);
    popOver.setArrowIndent(10);
    // the ControlsFX popover.css is a root stylesheet and would win over the scene stylesheets
    URL css = TableOverviewController.class.getResource("/de/mephisto/vpin/ui/stylesheet-popover.css");
    if (css != null) {
      popOver.getRoot().getStylesheets().add(css.toExternalForm());
    }
    popOver.setOnHidden(e -> {
      if (openPopOver == popOver) {
        openPopOver = null;
      }
    });
  }

  /**
   * Opens the issue popover of the game next to the given node (the status icon of the table row).
   * The server validates the table again, so the list also contains the issues after the first one
   * (the table list only knows the first issue); the popover is shown once they are loaded, so that
   * it is positioned with its final size.
   */
  public static void show(@NonNull Node owner, @NonNull TableOverviewController overviewController, @NonNull GameRepresentation game) {
    show(owner, overviewController, game, null);
  }

  /**
   * @param arrowLocation where the arrow sits, e.g. BOTTOM_LEFT to open above the owner; null = right of the
   *                      owner, upwards in the lower half of the screen
   */
  public static void show(@NonNull Node owner, @NonNull TableOverviewController overviewController, @NonNull GameRepresentation game,
                          PopOver.@Nullable ArrowLocation arrowLocation) {
    hideOpenPopover();
    int gameId = game.getId();
    Cursor cursor = owner.getCursor();
    owner.setCursor(Cursor.WAIT);
    JFXFuture.supplyAsync(() -> new LoadResult(client.getGameService().getValidations(gameId), loadRecordingScreens()))
        .thenAcceptLater(result -> {
          owner.setCursor(cursor);
          if (owner.getScene() == null || owner.getScene().getWindow() == null || !owner.getScene().getWindow().isShowing()) {
            return;
          }
          TableValidationPopover popover = new TableValidationPopover(overviewController, game);
          popover.recordingScreens = result.recordingScreens();
          popover.setValidations(result.validations());
          popover.show(owner, arrowLocation);
        })
        .onErrorLater(e -> {
          owner.setCursor(cursor);
          LOG.error("Failed to load validations for game {}: {}", gameId, e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("validation.popover.error", e.getMessage()));
        });
  }

  private void show(Node owner, PopOver.@Nullable ArrowLocation arrowLocation) {
    hideOpenPopover();
    openPopOver = popOver;
    Bounds bounds = owner.localToScreen(owner.getBoundsInLocal());
    Rectangle2D screen = null;
    if (bounds != null) {
      screen = Screen.getScreensForRectangle(bounds.getMinX(), bounds.getMinY(), 1, 1).stream().findFirst()
          .orElse(Screen.getPrimary()).getVisualBounds();
    }

    PopOver.ArrowLocation location = arrowLocation;
    if (location == null) {
      // the status column is the first column: open to the right, downwards or upwards, where there is more space
      location = PopOver.ArrowLocation.LEFT_TOP;
      if (bounds != null && bounds.getMaxY() - screen.getMinY() > screen.getMaxY() - bounds.getMinY()) {
        location = PopOver.ArrowLocation.LEFT_BOTTOM;
      }
    }
    if (bounds != null) {
      fitToAvailableHeight(bounds, screen, location);
    }
    growsUpwards = switch (location) {
      case LEFT_BOTTOM, RIGHT_BOTTOM, BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> true;
      default -> false;
    };
    popOver.setArrowLocation(location);
    if (bounds != null) {
      showAt(owner, bounds, location);
    }
    else {
      popOver.show(owner);
    }
  }

  /**
   * Same position as PopOver#show(Node), but owned by the scene root: JavaFX hides a popup as soon as its owner node is
   * hidden or removed from the scene, and every dismissal reloads the table, which replaces the status cell and hides
   * the footer error box for a moment.
   */
  private void showAt(Node owner, Bounds bounds, PopOver.ArrowLocation location) {
    double x = switch (location) {
      case LEFT_TOP, LEFT_CENTER, LEFT_BOTTOM -> bounds.getMaxX() - OWNER_OVERLAP;
      case RIGHT_TOP, RIGHT_CENTER, RIGHT_BOTTOM -> bounds.getMinX() + OWNER_OVERLAP;
      default -> bounds.getCenterX();
    };
    double y = switch (location) {
      case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> bounds.getMaxY() - OWNER_OVERLAP;
      case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> bounds.getMinY() + OWNER_OVERLAP;
      default -> bounds.getCenterY();
    };
    Scene scene = owner.getScene();
    popOver.show(scene.getRoot(), x, y);
    hideOnOutsideClick(scene);
  }

  /**
   * The auto-hide of JavaFX ignores clicks into the owner node, i.e. the whole window if the scene root is the owner.
   */
  private void hideOnOutsideClick(Scene scene) {
    EventHandler<MouseEvent> filter = e -> {
      if (popOver.isAutoHide() && popOver.isShowing()) {
        hide();
        // like the auto-hide: the click only closes the popover
        if (popOver.getConsumeAutoHidingEvents()) {
          e.consume();
        }
      }
    };
    scene.addEventFilter(MouseEvent.MOUSE_PRESSED, filter);
    popOver.addEventHandler(WindowEvent.WINDOW_HIDDEN, e -> scene.removeEventFilter(MouseEvent.MOUSE_PRESSED, filter));
  }

  /**
   * Lets the issue list use the screen height available in the opening direction; it only scrolls if the issues
   * do not fit. Set before showing: the popover is positioned with its size when it is shown.
   */
  private void fitToAvailableHeight(Bounds owner, Rectangle2D screen, PopOver.ArrowLocation location) {
    double available = switch (location) {
      // the popover starts at the owner and grows downwards
      case LEFT_TOP, RIGHT_TOP -> screen.getMaxY() - owner.getMinY();
      // the popover ends at the owner and grows upwards
      case LEFT_BOTTOM, RIGHT_BOTTOM -> owner.getMaxY() - screen.getMinY();
      // above / below the owner
      case BOTTOM_LEFT, BOTTOM_CENTER, BOTTOM_RIGHT -> owner.getMinY() - screen.getMinY();
      case TOP_LEFT, TOP_CENTER, TOP_RIGHT -> screen.getMaxY() - owner.getMaxY();
      default -> screen.getHeight() / 2;
    };
    double listHeight = available - popOver.getArrowSize() - WidgetFactory.scaleToFontSize(CHROME_HEIGHT) - SCREEN_MARGIN;
    scrollPane.setMaxHeight(Math.max(WidgetFactory.scaleToFontSize(MIN_LIST_HEIGHT), listHeight));
  }

  public static void hideOpenPopover() {
    if (openPopOver != null) {
      openPopOver.hide();
      openPopOver = null;
    }
  }

  private void hide() {
    popOver.hide();
  }

  private void setValidations(List<ValidationState> validations) {
    entries.getChildren().clear();

    List<ValidationState> screenIssues = new ArrayList<>();
    for (ValidationState validation : validations) {
      if (GameValidationTexts.isScreenAssetCode(validation.getCode())) {
        screenIssues.add(validation);
      }
    }

    boolean screensAdded = false;
    for (ValidationState validation : validations) {
      if (GameValidationTexts.isScreenAssetCode(validation.getCode())) {
        // the group takes the position of the first screen issue
        if (!screensAdded) {
          entries.getChildren().add(createScreensEntry(screenIssues));
          screensAdded = true;
        }
        continue;
      }
      entries.getChildren().add(createEntry(validation));
    }

    if (entries.getChildren().isEmpty()) {
      entries.getChildren().add(createInfo(Messages.get("validation.popover.none")));
    }
    refreshCount();
  }

  private void refreshCount() {
    int count = entries.getChildren().stream().filter(n -> n.getUserData() instanceof Integer).mapToInt(n -> (Integer) n.getUserData()).sum();
    countLabel.setText(count == 1 ? Messages.get("validation.popover.count_single") : Messages.get("validation.popover.count_plural", count));
  }

  //------------------------------------------- entries ---------------------------------------------------------------

  private Node createEntry(ValidationState validation) {
    int code = validation.getCode();
    String label;
    String text;
    try {
      LocalizedValidation localized = GameValidationTexts.getValidationResult(game, validation);
      label = localized.getLabel();
      text = localized.getText();
    }
    catch (Exception e) {
      // codes without a text, e.g. CODE_DUPLICATED_ROM
      label = GameValidationCode.name(code);
      text = null;
    }

    List<Button> actions = new ArrayList<>();
    if (code == CODE_VPX109_UNSUPPORTED) {
      addVpx109Actions(validation.getOptions(), actions);
    }
    else {
      addActions(code, validation.getOptions(), actions);
    }
    return createAlert(label, text, getHelpText(code), actions, null, List.of(code));
  }

  /**
   * One entry for all screen asset issues: a button per screen opens the asset manager for it
   */
  private Node createScreensEntry(List<ValidationState> screenIssues) {
    String label = screenIssues.size() == 1
        ? Messages.get("validation.popover.screens.label_single")
        : Messages.get("validation.popover.screens.label_plural", screenIssues.size());

    List<VPinScreen> screens = new ArrayList<>();
    FlowPane screenButtons = new FlowPane(6, 6);
    for (ValidationState issue : screenIssues) {
      VPinScreen screen = getScreen(issue.getCode());
      if (screen == null) {
        continue;
      }
      screens.add(screen);
      Button button = createButton(GameValidationTexts.getScreenName(issue.getCode()), "mdi2i-image-off-outline", () -> {
        hide();
        TableDialogs.openTableAssetsDialog(overviewController, game, screen);
      });
      button.setTooltip(new Tooltip(Messages.get("validation.action.asset_manager_screen", GameValidationTexts.getScreenName(issue.getCode()))));
      screenButtons.getChildren().add(button);
    }

    List<Button> actions = new ArrayList<>();
    if (!screens.isEmpty()) {
      actions.add(createButton(Messages.get("dialog.asset_manager"), "mdi2i-image-multiple-outline", () -> {
        hide();
        TableDialogs.openTableAssetsDialog(overviewController, game, screens.getFirst());
      }));
    }
    List<VPinScreen> recordable = getRecordableScreens(screens);
    if (!recordable.isEmpty() && MediaSupport.isSupported(game)) {
      Button recorderBtn = createButton(Messages.get("navigation.media_recorder"), "mdi2v-video-outline", () -> {
        hide();
        NavigationController.navigateTo(NavigationItem.MediaRecorder, new NavigationOptions(game.getId(), recordable));
      });
      recorderBtn.setTooltip(new Tooltip(Messages.get("validation.action.media_recorder_tooltip")));
      actions.add(recorderBtn);
    }

    List<Integer> codes = screenIssues.stream().map(ValidationState::getCode).toList();
    return createAlert(label, Messages.get("validation.popover.screens.text"), Messages.get("validation.help.media"), actions, screenButtons, codes);
  }

  /**
   * An sm-alert box (UI-STYLEGUIDE.md, 5a): icon, title, text, help line, actions; validator settings and dismiss
   * top right. The user data is the number of issues of the entry.
   */
  private Node createAlert(String label, @Nullable String text, @Nullable String help, List<Button> actions,
                           @Nullable Node extraContent, List<Integer> codes) {
    FontIcon alertIcon = new FontIcon("mdi2e-exclamation-thick");
    alertIcon.setIconSize(14);
    alertIcon.getStyleClass().add("c-icon-white");
    StackPane iconPane = new StackPane(alertIcon);
    iconPane.getStyleClass().add("sm-alert-icon");
    iconPane.setMinSize(24, 24);
    iconPane.setMaxSize(24, 24);

    VBox body = new VBox(2);
    HBox.setHgrow(body, Priority.ALWAYS);
    Label titleLabel = new Label(label);
    titleLabel.getStyleClass().add("sm-alert-title");
    titleLabel.setWrapText(true);
    titleLabel.setMaxWidth(Double.MAX_VALUE);
    body.getChildren().add(titleLabel);

    if (text != null && !text.isBlank()) {
      body.getChildren().add(createAlertText(text));
    }

    if (help != null && !help.isBlank()) {
      FontIcon helpIcon = new FontIcon("mdi2l-lightbulb-on-outline");
      helpIcon.setIconSize(14);
      helpIcon.getStyleClass().add("c-icon-error-text-light");
      Label helpLabel = createAlertText(help);
      HBox.setHgrow(helpLabel, Priority.ALWAYS);
      HBox helpRow = new HBox(6, helpIcon, helpLabel);
      helpRow.setAlignment(Pos.TOP_LEFT);
      helpRow.setPadding(new Insets(6, 0, 0, 0));
      body.getChildren().add(helpRow);
    }

    if (extraContent != null) {
      VBox.setMargin(extraContent, new Insets(8, 0, 0, 0));
      body.getChildren().add(extraContent);
    }

    if (!actions.isEmpty()) {
      FlowPane actionRow = new FlowPane(6, 6);
      actionRow.getChildren().addAll(actions);
      VBox.setMargin(actionRow, new Insets(8, 0, 0, 0));
      body.getChildren().add(actionRow);
    }

    Button settingsBtn = new Button();
    settingsBtn.getStyleClass().add("sm-alert-button");
    settingsBtn.setGraphic(createAlertIcon("mdi2c-cog-outline"));
    settingsBtn.setTooltip(new Tooltip(Messages.get("validation.action.validator_settings")));
    settingsBtn.setOnAction(e -> {
      hide();
      openValidatorSettings(codes.getFirst());
    });

    Button dismissBtn = new Button();
    dismissBtn.getStyleClass().add("sm-alert-close");
    FontIcon closeIcon = new FontIcon("mdi2c-close");
    closeIcon.setIconSize(16);
    closeIcon.getStyleClass().add("c-icon-error-text");
    dismissBtn.setGraphic(closeIcon);
    dismissBtn.setTooltip(new Tooltip(codes.size() == 1 ? Messages.get("validation.popover.dismiss") : Messages.get("validation.popover.dismiss_group")));

    HBox buttons = new HBox(6, settingsBtn, dismissBtn);
    buttons.setAlignment(Pos.TOP_RIGHT);

    HBox row = new HBox(12, iconPane, body, buttons);
    VBox alert = new VBox(row);
    alert.getStyleClass().add("sm-alert");
    alert.setPadding(new Insets(10, 12, 10, 12));
    alert.setUserData(codes.size());

    dismissBtn.setOnAction(e -> {
      if (dismiss(codes)) {
        removeEntry(alert);
      }
    });
    return alert;
  }

  /**
   * The confirmation dialog takes the focus, which would close the auto-hiding popover.
   */
  private boolean dismiss(List<Integer> codes) {
    popOver.setAutoHide(false);
    content.setMouseTransparent(true);
    try {
      return DismissalUtil.dismissValidations(game, codes);
    }
    finally {
      content.setMouseTransparent(false);
      popOver.setAutoHide(true);
    }
  }

  /**
   * Fades the entry out, then collapses it, so that the popover shrinks with it. Closes the popover with the last entry.
   */
  private void removeEntry(Region entry) {
    // not counted anymore and no second click while it fades out
    entry.setUserData(null);
    entry.setMouseTransparent(true);
    if (entries.getChildren().stream().noneMatch(n -> n.getUserData() instanceof Integer)) {
      hide();
      return;
    }
    refreshCount();

    FadeTransition fade = new FadeTransition(FADE_DURATION, entry);
    fade.setToValue(0);
    fade.setOnFinished(e -> collapseEntry(entry));
    fade.play();
  }

  private void collapseEntry(Region entry) {
    double height = entry.getHeight();
    contentHeight = content.prefHeight(content.getWidth());

    // the content keeps its height and would be painted over the next entry
    Rectangle clip = new Rectangle();
    clip.widthProperty().bind(entry.widthProperty());
    clip.heightProperty().bind(entry.heightProperty());
    entry.setClip(clip);
    entry.setMinHeight(0);

    Transition collapse = new Transition() {
      {
        setCycleDuration(COLLAPSE_DURATION);
        setInterpolator(Interpolator.EASE_BOTH);
      }

      @Override
      protected void interpolate(double frac) {
        entry.setPrefHeight(height * (1 - frac));
        entry.setMaxHeight(height * (1 - frac));
        // the spacing to the next entry disappears too
        VBox.setMargin(entry, new Insets(0, 0, -ENTRY_SPACING * frac, 0));
        keepBottomEdge();
      }
    };
    collapse.setOnFinished(e -> entries.getChildren().remove(entry));
    collapse.play();
  }

  /**
   * Moves a popover that grows upwards by the height its content is about to lose. Must be called before the layout
   * pass: moving the popover from a height listener or with PopupWindow#setAnchorLocation ends in an endless loop
   * between the popup window and the PopOverSkin, which paints its border again for every position.
   */
  private void keepBottomEdge() {
    double newHeight = content.prefHeight(content.getWidth());
    if (growsUpwards && popOver.isShowing()) {
      popOver.setAnchorY(popOver.getAnchorY() + contentHeight - newHeight);
    }
    contentHeight = newHeight;
  }

  private static Label createAlertText(String text) {
    Label label = new Label(text);
    label.getStyleClass().add("sm-alert-text");
    label.setWrapText(true);
    label.setMaxWidth(Double.MAX_VALUE);
    label.setMinHeight(Region.USE_PREF_SIZE);
    return label;
  }

  private static Node createInfo(String text) {
    FontIcon icon = new FontIcon("mdi2i-information-outline");
    icon.setIconSize(18);
    icon.getStyleClass().add("c-icon-info");
    Label label = new Label(text);
    label.getStyleClass().add("sm-hint");
    label.setWrapText(true);
    HBox.setHgrow(label, Priority.ALWAYS);
    HBox box = new HBox(10, icon, label);
    box.setAlignment(Pos.CENTER_LEFT);
    box.getStyleClass().add("sm-inset");
    box.setPadding(new Insets(10, 12, 10, 12));
    return box;
  }

  private static FontIcon createAlertIcon(String literal) {
    FontIcon icon = new FontIcon(literal);
    icon.setIconSize(16);
    icon.getStyleClass().add("c-icon-error-text-light");
    return icon;
  }

  private Button createButton(String text, String icon, Runnable action) {
    Button button = new Button(text);
    button.getStyleClass().add("sm-alert-button");
    button.setGraphic(createAlertIcon(icon));
    button.setOnAction(e -> action.run());
    return button;
  }

  //------------------------------------------- actions ---------------------------------------------------------------

  private void addActions(int code, List<String> options, List<Button> actions) {
    switch (code) {
      case CODE_VPX_NOT_EXISTS -> addTableData(actions);
      case CODE_NO_ROM -> {
        addSection(actions, Section.ScriptDetails);
        addTableData(actions);
      }
      case CODE_ROM_NOT_EXISTS -> {
        addRomRepair(actions);
        addRomCreation(actions);
        addSection(actions, Section.ScriptDetails);
        addSection(actions, Section.Mame);
      }
      case CODE_ROM_INVALID -> {
        addRomRepair(actions);
        addRomCreation(actions);
        addSection(actions, Section.Mame);
        addPreferences(actions, "mame", "preferences.nav.mame");
      }
      case CODE_NVOFFSET_MISMATCH -> {
        addSection(actions, Section.Mame);
        addScriptEditor(actions);
      }
      case CODE_VR_DISABLED -> {
        addScriptEditor(actions);
        addPreferences(actions, "vr", "preferences.nav.vr");
      }
      case CODE_NO_DIRECTB2S_OR_PUPPACK -> {
        addSection(actions, Section.Vps);
        addSection(actions, Section.Backglass);
        if (Features.PUPPACKS_ENABLED) {
          addSection(actions, Section.PupPack);
        }
      }
      case CODE_NO_DIRECTB2S_AND_PUPPACK_DISABLED -> addSection(actions, Section.PupPack);
      case CODE_NO_DMDFOLDER -> {
        addSection(actions, Section.DMD);
        addSection(actions, Section.ScriptDetails);
      }
      case CODE_BACKGLASS_AND_BACKGLASSES_DISABLED -> {
        addSection(actions, Section.Backglass);
        addPreferences(actions, "backglass", "preferences.nav.backglass_server");
      }
      case CODE_ALT_SOUND_NOT_ENABLED -> {
        addSection(actions, Section.Mame);
        addSection(actions, Section.AltSound);
      }
      case CODE_ALT_SOUND_FILE_MISSING, CODE_ALT_SOUND_VPX109_UNUSED -> addSection(actions, Section.AltSound);
      case CODE_ALT_SOUND_INVALID_ROWS -> {
        Button button = createButton(Messages.get("validation.action.remove_invalid_rows"), "mdi2a-auto-fix", this::removeInvalidAltSoundRows);
        button.setTooltip(new Tooltip(Messages.get("validation.action.remove_invalid_rows_tooltip")));
        actions.add(button);
        addSection(actions, Section.AltSound);
      }
      case CODE_FORCE_STEREO -> addSection(actions, Section.Mame);
      case CODE_PUP_PACK_FILE_MISSING -> addSection(actions, Section.PupPack);
      case CODE_MUSIC_FILE_MISSING -> {
        addSection(actions, Section.ScriptDetails);
        addScriptEditor(actions);
      }
      case CODE_VPS_MAPPING_MISSING -> {
        actions.add(createButton(Messages.get("validation.action.auto_match"), "mdi2a-auto-fix", () -> {
          hide();
          TableDialogs.openAutoMatch(List.of(game));
        }));
        addSection(actions, Section.Vps);
      }
      case CODE_VPS_ALTCOLOR_MISSING -> {
        addSection(actions, Section.Vps);
        addSection(actions, Section.AltColor);
      }
      case CODE_VPS_ALTSOUND_MISSING -> {
        addSection(actions, Section.Vps);
        addSection(actions, Section.AltSound);
      }
      case CODE_VPS_PUPPACK_MISSING -> {
        addSection(actions, Section.Vps);
        addSection(actions, Section.PupPack);
      }
      case CODE_ALT_COLOR_COLORIZE_DMD_ENABLED, CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED -> {
        addSection(actions, Section.Mame);
        addSection(actions, Section.AltColor);
      }
      case CODE_ALT_COLOR_SERUM_CROMC_REQUIRED -> {
        // not set for Serum v1 files and by older servers
        if (options.contains(GameValidationCode.OPTION_SERUM_CONVERTIBLE)) {
          Button button = createButton(Messages.get("validation.action.convert_crz"), "mdi2p-palette-outline", this::convertSerumFile);
          button.setTooltip(new Tooltip(Messages.get("validation.action.convert_crz_tooltip")));
          actions.add(button);
        }
        addSection(actions, Section.AltColor);
      }
      case CODE_ALT_COLOR_FILES_MISSING, CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED,
           CODE_ALT_COLOR_VPX109_UNUSED -> addSection(actions, Section.AltColor);
      case CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING -> {
        addSection(actions, Section.AltColor);
        addPreferences(actions, "mame", "preferences.nav.mame");
      }
      case CODE_VPX109_ASSETS_REMAINING -> actions.add(createButton(Messages.get("validation.action.copy_legacy_assets"), "mdi2c-content-copy", () -> {
        hide();
        TableDialogs.openLegacyAssetsDialog(game);
      }));
      case CODE_SCRIPT_CONTROLLER_STOP_MISSING -> addScriptEditor(actions);
      case CODE_SCRIPT_FILES_MISSING -> {
        addSection(actions, Section.ScriptDetails);
        addScriptEditor(actions);
      }
      default -> {
        // the validator settings are offered for every entry
      }
    }
  }

  /**
   * The sidebar sections of the issues, some issues share a section
   */
  private void addVpx109Actions(List<String> options, List<Button> actions) {
    options.stream()
        .map(Vpx109Issue::fromOption)
        .filter(Objects::nonNull)
        .map(issue -> switch (issue) {
          case PAC -> Section.AltColor;
          case B2SPRO, BACKGLASS_PLUGIN_CONFLICT, BACKGLASS_PLUGIN_MISSING, RES_FILE -> Section.Backglass;
          case PINSOUND, NIX_INVALID, VPMU_PLUGIN_MISSING, VPMU_PLUGIN_DISABLED, VPMU_NO_LAYOUT -> null;
          case NVOFFSET -> Section.Mame;
          case PUP_CUSTOMPOS_LOOP, PUP_DMD, PUP_DMD_UNCERTAIN -> Section.PupPack;
          case VPINSPA, VPMU_OLD_SCRIPT -> Section.ScriptDetails;
        })
        .filter(Objects::nonNull)
        .distinct()
        .forEach(section -> addSection(actions, section));

    List<Vpx109Issue> issues = options.stream().map(Vpx109Issue::fromOption).filter(Objects::nonNull).toList();
    if (issues.contains(Vpx109Issue.NVOFFSET)) {
      addScriptEditor(actions);
    }
    if (issues.contains(Vpx109Issue.PAC)) {
      Button button = createButton(Messages.get("validation.action.convert_pac"), "mdi2p-palette-outline", this::convertPacFile);
      button.setTooltip(new Tooltip(Messages.get("validation.action.convert_pac_tooltip")));
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.PUP_DMD)) {
      Button button = createButton(Messages.get("validation.action.place_pup_dmd"), "mdi2d-dots-grid", this::placePupDmd);
      button.setTooltip(new Tooltip(Messages.get("validation.action.place_pup_dmd_tooltip")));
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.PUP_DMD_UNCERTAIN)) {
      Button button = createButton(Messages.get("validation.action.confirm_pup_dmd"), "mdi2c-check", this::confirmPupDmd);
      button.setTooltip(new Tooltip(Messages.get("validation.action.confirm_pup_dmd_tooltip")));
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.VPMU_NO_LAYOUT)) {
      Button button = createButton(Messages.get("validation.action.vpmu_layout"), "mdi2m-monitor", this::openDisplayLayout);
      button.setTooltip(new Tooltip(Messages.get("validation.action.vpmu_layout_tooltip")));
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.VPMU_OLD_SCRIPT)) {
      addScriptEditor(actions);
      Button button = createButton(Messages.get("validation.action.vpmu_script"), "mdi2a-auto-fix", () -> {
        hide();
        VpmuSupport.updateScript(game);
      });
      button.setTooltip(new Tooltip(Messages.get("validation.action.vpmu_script_tooltip")));
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.VPMU_PLUGIN_MISSING) || issues.contains(Vpx109Issue.VPMU_PLUGIN_DISABLED)) {
      Button button = createButton(Messages.get(issues.contains(Vpx109Issue.VPMU_PLUGIN_MISSING) ? "validation.action.vpmu_plugin_install"
          : "validation.action.vpmu_plugin_enable"), "mdi2p-puzzle-outline", () -> {
        hide();
        VpmuSupport.enablePlugin(game);
      });
      actions.addFirst(button);
    }
    if (issues.contains(Vpx109Issue.NIX_INVALID)) {
      addSection(actions, Section.TableData);
    }
    // the "ROM / PinMAME" section does not show the VPinMAME options of these tables
    if (issues.contains(Vpx109Issue.PINSOUND)) {
      actions.add(createButton(Messages.get("validation.action.reset_sound_mode"), "mdi2v-volume-high", this::resetSoundMode));
    }
  }

  private void openDisplayLayout() {
    hide();
    JFXFuture.supplyAsync(() -> client.getVpxService().getNixieSettings(game.getEmulatorId(), game.getId()))
        .thenAcceptLater(settings -> {
          if (settings != null && BackglassManagerDialogs.openNixieLayout(game.getEmulatorId(), game.getId(), settings) != BackglassManagerDialogs.NixieChange.NONE) {
            EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to read the Nixie settings of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  private void placePupDmd() {
    hide();
    JFXFuture.supplyAsync(() -> client.getPupPackService().writeDmdPosition(game.getId()))
        .thenAcceptLater(placed -> {
          EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          if (!placed) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.pup_dmd_failed"));
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to place the DMD on the PUP pack of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  private void confirmPupDmd() {
    hide();
    JFXFuture.supplyAsync(() -> client.getPupPackService().confirmDmdPosition(game.getId()))
        .thenAcceptLater(confirmed -> EventManager.getInstance().notifyTableChange(game.getId(), game.getRom()))
        .onErrorLater(e -> {
          LOG.error("Failed to confirm the DMD position on the PUP pack of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), e.getMessage());
        });
  }

  private void convertPacFile() {
    hide();
    JFXFuture.supplyAsync(() -> client.getAltColorService().convertPacFile(game.getId()))
        .thenAcceptLater(result -> {
          if (!StringUtils.isEmpty(result.getError())) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.pac_conversion_failed", result.getError()));
            return;
          }
          EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          WidgetFactory.showInformation(Studio.stage, Messages.get("msg.pac_converted", game.getGameDisplayName()), null);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to convert the .pac file of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.pac_conversion_failed", e.getMessage()));
        });
  }

  private void convertSerumFile() {
    hide();
    JFXFuture.supplyAsync(() -> client.getAltColorService().convertSerumFile(game.getId()))
        .thenAcceptLater(result -> {
          if (!StringUtils.isEmpty(result.getError())) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.crz_conversion_failed", result.getError()));
            return;
          }
          EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          WidgetFactory.showInformation(Studio.stage, Messages.get("msg.pac_converted", game.getGameDisplayName()), null);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to convert the .cRZ file of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.crz_conversion_failed", e.getMessage()));
        });
  }

  private void removeInvalidAltSoundRows() {
    hide();
    JFXFuture.supplyAsync(() -> client.getAltSoundService().removeInvalidRows(game.getId()))
        .thenAcceptLater(result -> {
          if (!StringUtils.isEmpty(result.getError())) {
            WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.remove_invalid_rows_failed", result.getError()));
            return;
          }
          EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
          WidgetFactory.showInformation(Studio.stage, Messages.get("msg.invalid_rows_removed", game.getGameDisplayName()), null);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to remove the invalid ALT sound lines of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.remove_invalid_rows_failed", e.getMessage()));
        });
  }

  private void resetSoundMode() {
    hide();
    Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage,
        Messages.get("msg.reset_sound_mode", game.getGameDisplayName()), Messages.get("dialog.reset_sound_mode_hint"));
    if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
      return;
    }
    try {
      client.getMameService().resetSoundMode(game.getId());
      EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
    }
    catch (Exception e) {
      LOG.error("Failed to reset the sound mode of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
      WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_mame_settings", e.getMessage()));
    }
  }

  private void addSection(List<Button> actions, Section section) {
    if (!overviewController.isSidebarSectionAvailable(section)) {
      return;
    }
    String name = section == Section.Mame ? TablesSidebarController.getMameSectionName(game) : Messages.get(switch (section) {
      case TableData -> "pref.restore_backup.table_data";
      case Backglass -> "backglass.directb2s_admin.backglass";
      case DMD -> "backups.backups.dmd";
      case AltSound -> "backups.backup_restore.alt_sound";
      case AltColor -> "backups.backup_restore.alt_color";
      case Pov -> "tables.tables_sidebar.table_pov_file_point_of_view";
      case Mame -> "components.components.vpin_mame";
      case Vps -> "pref.vps.virtual_pinball_spreadsheet";
      case ScriptDetails -> "tables.tables_sidebar.script_details";
      case PupPack -> "backups.backup_restore.pup_pack";
    });
    String icon = switch (section) {
      case TableData -> "mdi2f-file-document-outline";
      case Backglass -> "mdi2a-alpha-b-box-outline";
      case DMD -> "mdi2d-dots-grid";
      case AltSound -> "mdi2v-volume-high";
      case AltColor -> "mdi2p-palette-outline";
      case Pov -> "mdi2c-camera-outline";
      case Mame -> "mdi2c-chip";
      case Vps -> "mdi2f-format-list-checkbox";
      case ScriptDetails -> "mdi2c-code-braces";
      case PupPack -> "mdi2v-video-outline";
    };
    Button button = createButton(name, icon, () -> {
      hide();
      overviewController.showSidebarSection(game, section);
    });
    button.setTooltip(new Tooltip(Messages.get("validation.action.section_tooltip", name)));
    actions.add(button);
  }

  private void addTableData(List<Button> actions) {
    actions.add(createButton(Messages.get("dialog.table_data_manager"), "mdi2t-table-edit", () -> {
      hide();
      TableDialogs.openTableDataDialog(overviewController, game);
    }));
  }

  private void addRomCreation(List<Button> actions) {
    if (!VpmuSupport.isRomCreationSupported(game)) {
      return;
    }
    Button button = createButton(Messages.get("tables.vpmu.create_rom"), "mdi2c-chip", () -> {
      hide();
      VpmuSupport.openRomDialog(game);
    });
    button.setTooltip(new Tooltip(Messages.get("tables.vpmu.create_rom_tooltip")));
    actions.add(button);
  }

  private void addRomRepair(List<Button> actions) {
    Button button = createButton(Messages.get("validation.action.find_rom_files"), "mdi2f-file-search-outline", this::repairRom);
    button.setTooltip(new Tooltip(Messages.get("validation.action.find_rom_files_tooltip")));
    actions.add(button);
  }

  /**
   * Searches the missing files in the other ROM folders, e.g. the parent ROM or the same ROM with another name.
   */
  private void repairRom() {
    hide();
    JFXFuture.supplyAsync(() -> client.getMameService().repairRom(game.getId()))
        .thenAcceptLater(result -> {
          switch (result.getStatus()) {
            case REPAIRED -> {
              EventManager.getInstance().notifyTableChange(game.getId(), game.getRom());
              WidgetFactory.showInformation(Studio.stage, Messages.get("msg.rom_repaired", result.getRom()),
                  Messages.get("msg.rom_repaired_files"), String.join("\n", result.getSources()));
            }
            case COMPLETE -> WidgetFactory.showInformation(Studio.stage, Messages.get("msg.rom_complete", result.getRom()), null);
            case UNKNOWN_ROM -> WidgetFactory.showInformation(Studio.stage, Messages.get("msg.rom_unknown", result.getRom()), null);
            case NOT_FOUND -> WidgetFactory.showInformation(Studio.stage, Messages.get("msg.rom_not_found", result.getRom()),
                Messages.get("msg.rom_not_found_hint"));
          }
        })
        .onErrorLater(e -> {
          LOG.error("Failed to repair the ROM of {}: {}", game.getGameDisplayName(), e.getMessage(), e);
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.rom_repair_failed", e.getMessage()));
        });
  }

  private void addScriptEditor(List<Button> actions) {
    if (!client.getEmulatorService().isVpxGame(game)) {
      return;
    }
    actions.add(createButton(Messages.get("validation.action.edit_script"), "mdi2f-file-code-outline", () -> {
      hide();
      VBSManager.getInstance().edit(Optional.of(game));
    }));
  }

  private void addPreferences(List<Button> actions, String page, String nameKey) {
    Button button = createButton(Messages.get(nameKey), "mdi2c-cog-outline", () -> {
      hide();
      PreferencesController.open(page);
    });
    button.setTooltip(new Tooltip(Messages.get("validation.action.preferences_tooltip", Messages.get(nameKey))));
    actions.add(button);
  }

  /**
   * Opens the validator preferences matching the code: screen validators for the screen assets, table validators otherwise
   */
  public static void openValidatorSettings(int code) {
    if (GameValidationTexts.isScreenAssetCode(code)) {
      PreferencesController.open("validators_screens");
    }
    else {
      PreferencesController.open("validators_vpx");
    }
  }

  //------------------------------------------- helpers ---------------------------------------------------------------

  @Nullable
  private static VPinScreen getScreen(int code) {
    for (VPinScreen screen : VPinScreen.values()) {
      if (screen.getValidationCode() == code) {
        return screen;
      }
    }
    return null;
  }

  private record LoadResult(List<ValidationState> validations, List<VPinScreen> recordingScreens) {
  }

  private static List<VPinScreen> loadRecordingScreens() {
    if (!Features.RECORDER) {
      return List.of();
    }
    try {
      return client.getRecorderService().getRecordingScreens().stream().map(FrontendPlayerDisplay::getScreen).toList();
    }
    catch (Exception e) {
      LOG.warn("Failed to read the recording screens: {}", e.getMessage());
      return List.of();
    }
  }

  private List<VPinScreen> getRecordableScreens(List<VPinScreen> screens) {
    return screens.stream().filter(recordingScreens::contains).toList();
  }

  @Nullable
  private static String getHelpText(int code) {
    String key = switch (code) {
      case CODE_VPX_NOT_EXISTS -> "vpx_not_exists";
      case CODE_NO_ROM -> "no_rom";
      case CODE_ROM_NOT_EXISTS -> "rom_not_exists";
      case CODE_ROM_INVALID -> "rom_invalid";
      case CODE_NVOFFSET_MISMATCH -> "nvoffset_mismatch";
      case CODE_VR_DISABLED -> "vr_disabled";
      case CODE_DUPLICATED_ROM -> "duplicated_rom";
      case CODE_SCREEN_SIZE_ISSUE -> "screen_size_issue";
      case CODE_NO_DIRECTB2S_OR_PUPPACK -> "no_directb2s_or_puppack";
      case CODE_NO_DIRECTB2S_AND_PUPPACK_DISABLED -> "no_directb2s_and_puppack_disabled";
      case CODE_NO_DMDFOLDER -> "no_dmdfolder";
      case CODE_BACKGLASS_AND_BACKGLASSES_DISABLED -> "backglass_and_backglasses_disabled";
      case CODE_ALT_SOUND_NOT_ENABLED -> "alt_sound_not_enabled";
      case CODE_ALT_SOUND_FILE_MISSING -> "alt_sound_file_missing";
      case CODE_ALT_SOUND_VPX109_UNUSED -> "alt_sound_vpx109_unused";
      case CODE_ALT_SOUND_INVALID_ROWS -> "alt_sound_invalid_rows";
      case CODE_FORCE_STEREO -> "force_stereo";
      case CODE_PUP_PACK_FILE_MISSING -> "pup_pack_file_missing";
      case CODE_MUSIC_FILE_MISSING -> "music_file_missing";
      case CODE_VPS_MAPPING_MISSING -> "vps_mapping_missing";
      case CODE_VPS_ALTCOLOR_MISSING -> "vps_altcolor_missing";
      case CODE_VPS_ALTSOUND_MISSING -> "vps_altsound_missing";
      case CODE_VPS_PUPPACK_MISSING -> "vps_puppack_missing";
      case CODE_ALT_COLOR_COLORIZE_DMD_ENABLED -> "alt_color_colorize_dmd_enabled";
      case CODE_ALT_COLOR_EXTERNAL_DMD_NOT_ENABLED -> "alt_color_external_dmd_not_enabled";
      case CODE_ALT_COLOR_FILES_MISSING -> "alt_color_files_missing";
      case CODE_ALT_COLOR_SERUM_CROMC_REQUIRED -> "alt_color_serum_cromc_required";
      case CODE_ALT_COLOR_SERUM_V1_UNSUPPORTED -> "alt_color_serum_v1_unsupported";
      case CODE_ALT_COLOR_VPX109_UNUSED -> "alt_color_vpx109_unused";
      case CODE_ALT_COLOR_DMDDEVICE_FILES_MISSING -> "alt_color_dmddevice_files_missing";
      case CODE_SCRIPT_CONTROLLER_STOP_MISSING -> "script_controller_stop_missing";
      case CODE_SCRIPT_FILES_MISSING -> "script_files_missing";
      case CODE_VPX109_UNSUPPORTED -> "vpx109_unsupported";
      case CODE_VPX109_ASSETS_REMAINING -> "vpx109_assets_remaining";
      default -> null;
    };
    return key != null ? Messages.get("validation.help." + key) : null;
  }
}
