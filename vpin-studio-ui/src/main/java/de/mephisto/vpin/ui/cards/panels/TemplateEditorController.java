package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.ui.util.ThemeColors;
import de.mephisto.vpin.commons.fx.ConfirmationResult;
import de.mephisto.vpin.commons.fx.Debouncer;
import de.mephisto.vpin.commons.fx.cards.*;
import de.mephisto.vpin.commons.utils.JFXFuture;
import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.commons.utils.media.AssetMediaPlayer;
import de.mephisto.vpin.commons.utils.media.MediaPlayerListener;
import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.restclient.cards.CardResolution;
import de.mephisto.vpin.restclient.cards.CardSettings;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import de.mephisto.vpin.restclient.games.FrontendMediaItemRepresentation;
import de.mephisto.vpin.restclient.games.FrontendMediaRepresentation;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.restclient.preferences.UISettings;
import de.mephisto.vpin.ui.NavigationController;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.WaitOverlayController;
import de.mephisto.vpin.ui.cards.DesignMode;
import de.mephisto.vpin.ui.cards.DesignerGeneratorProgressModel;
import de.mephisto.vpin.ui.cards.HighscoreCardsController;
import de.mephisto.vpin.ui.cards.TemplateAssigmentProgressModel;
import de.mephisto.vpin.ui.events.EventManager;
import de.mephisto.vpin.ui.tables.TableDialogs;
import de.mephisto.vpin.ui.util.*;
import javafx.application.Platform;
import javafx.beans.value.ChangeListener;
import javafx.beans.value.ObservableValue;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.fxml.Initializable;
import javafx.geometry.Insets;
import javafx.scene.Parent;
import javafx.scene.control.*;
import javafx.scene.image.Image;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.*;
import javafx.scene.media.Media;
import javafx.scene.paint.Color;
import javafx.scene.shape.Rectangle;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.File;
import java.net.URI;
import java.net.URL;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.*;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class TemplateEditorController implements Initializable, MediaPlayerListener {
  private final static Logger LOG = LoggerFactory.getLogger(TemplateEditorController.class);

  @FXML
  private TabPane tabPane;

  @FXML
  private ToolBar toolbar;

  @FXML
  private Tab highscoreCardsTab;

  @FXML
  private Tab instructionCardsTab;

  @FXML
  private Tab wheelsTab;

  @FXML
  private ComboBox<CardTemplate> templateCombo;

  @FXML
  private Button createBtn;

  @FXML
  private Button exportBtn;

  @FXML
  private Button importBtn;

  @FXML
  private Button renameBtn;

  @FXML
  private Button deleteBtn;

  @FXML
  private Button stopBtn;

  @FXML
  private Button dataManagerBtn;
  @FXML
  private Button assetManagerBtn;

  @FXML
  private Accordion accordion;
  @FXML
  private Label resolutionLabel;
  @FXML
  private Label nagBarLabel;

  @FXML
  private LayerEditorOverlayController layerEditorOverlayController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorBackgroundController layerEditorBackgroundController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorFrameController layerEditorFrameController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorCanvasController layerEditorCanvasController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorTitleController layerEditorTitleController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorTableNameController layerEditorTableNameController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorWheelController layerEditorWheelController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorManufacturerController layerEditorManufacturerController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorOtherMediaController layerEditorOtherMediaController; //fxml magic! Not unused -> id + "Controller"
  @FXML
  private LayerEditorScoresController layerEditorScoresController; //fxml magic! Not unused -> id + "Controller"

  @FXML
  private StackPane previewStack;
  @FXML
  private Pane previewPanel;
  @FXML
  private BorderPane previewOverlayPanel;

  private Parent waitOverlay;

  @FXML
  private ToggleButton cardModeBtn;
  @FXML
  private ToggleButton templateModeBtn;

  /**
   * The live preview component
   * Disable autosizing as this is imposed by container
   */
  private CardGraphicsHighscore cardPreview = new CardGraphicsHighscore(false);

  @FXML
  private Pane mediaPlayerControl;

  @FXML
  private Button generateAllBtn;

  @FXML
  private Button generateWheelBtn;

  @FXML
  private Button generateBtn;

  @FXML
  private Button openImageBtn;

  @FXML
  private Button folderBtn;

  @FXML
  private Pane nagBar;



  /**
   * the dragboxes, today only used at a time
   */
  private List<PositionResizer> dragBoxes = new ArrayList<>();

  public Debouncer cardTemplateSaveDebouncer = new Debouncer();

  private CardTemplateBinder templateBeanBinder;

  private HighscoreCardsController highscoreCardsController;

  private AssetMediaPlayer assetMediaPlayer;

  /** Last size of the card preview, used to size media players created before the first layout */
  private double previewWidth = -1;
  private double previewHeight = -1;

  private Optional<GameRepresentation> gameRepresentation = Optional.empty();
  private TemplateComboChangeListener templateComboChangeListener;

  /**
   * A template selected before the card resolution was known, it is loaded once the resolution is there
   */
  private CardTemplate pendingTemplate;

  /**
   * Incremented with every preview request, so that a slow response for a previous table is ignored
   */
  private int previewRequestId = 0;


  @FXML
  private void onOpenImage() {
    if (gameRepresentation.isPresent()) {
      TableDialogs.openMediaDialog(Studio.stage, Messages.get("common.preview"), client.getHighscoreCardsService().getHighscoreCardUrl(gameRepresentation.get(), getSelectedTemplateType()), "image/png");
    }
  }

  @FXML
  private void onAssetManager() {
    if (gameRepresentation.isPresent()) {
      HighscoreCardsController.onAssetManager(getDesignMode(), gameRepresentation.get());
    }
  }


  @FXML
  private void onDataManager() {
    if (gameRepresentation.isPresent()) {
      TableDialogs.openTableDataDialog(null, gameRepresentation.get());
    }
  }

  @FXML
  private void onGenerateAll() {
    CardSettings cardSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
    String targetScreen = cardSettings.getPopperScreen();
    if (StringUtils.isEmpty(targetScreen)) {
      WidgetFactory.showAlert(stage, Messages.get("dialog.no_target_screen_selected"), Messages.get("dialog.select_a_target_screen_in_the_preferences"));
    }
    else {
      // the tables shown in the designer, i.e. of the selected emulator
      List<GameRepresentation> games = highscoreCardsController.getData();
      ProgressDialog.createProgressDialog(new DesignerGeneratorProgressModel(client, Messages.get("cards.template_editor.generating_media"), games, getSelectedTemplateType()));
    }
  }


  @FXML
  private void onFolderBtn() {
    VPinScreen screen = null;
    switch (getSelectedTemplateType()) {
      case HIGSCORE_CARD:
        CardSettings cardSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
        String popperScreen = cardSettings.getPopperScreen();
        screen = StringUtils.isNotEmpty(popperScreen) ? VPinScreen.valueOfScreen(popperScreen) : null;
        if (screen == null) {
          WidgetFactory.showAlert(stage, Messages.get("dialog.no_target_screen_selected"), Messages.get("dialog.select_a_target_screen_in_the_preferences"));
          return;
        }
        break;
      case INSTRUCTIONS_CARD:
        screen = VPinScreen.GameHelp;
        break;
      case WHEEL:
        screen = VPinScreen.Wheel;
        break;
    }
    if (screen != null) {
      // the media folder of the selected table: the cards are written there, and Standalone has no emulator
      // media folder (game id -1 returns null)
      int gameId = gameRepresentation.map(GameRepresentation::getId).orElse(-1);
      File screenDir = client.getFrontendService().getMediaDirectory(gameId, screen);
      if (screenDir == null && gameId >= 0) {
        screenDir = client.getFrontendService().getMediaDirectory(-1, screen);
      }
      SystemUtil.openFolder(screenDir);
    }
  }

  @FXML
  private void onStart() {
    if (assetMediaPlayer != null) {
      assetMediaPlayer.play();
    }
  }

  @FXML
  private void onStop() {
    if (assetMediaPlayer != null) {
      assetMediaPlayer.pause();
    }
  }

  /**
   * Template names must be unique within a template type (the tabs)
   */
  public boolean checkDuplicate(String s) {
    List<CardTemplate> items = client.getHighscoreCardTemplatesClient().getTemplates(getSelectedTemplateType());
    Optional<CardTemplate> duplicate = items.stream().filter(t -> t.getName().equals(s)).findFirst();
    if (duplicate.isPresent()) {
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.a_template_with_the_name_already_exist", String.valueOf(s)));
      return true;
    }
    return false;
  }

  @FXML
  private void onImport(ActionEvent e) {
    String gameName = gameRepresentation.get().getGameName();
    if (gameName.contains("(")) {
      gameName = gameName.substring(0, gameName.indexOf("("));
    }
    if (gameName.contains("[")) {
      gameName = gameName.substring(0, gameName.indexOf("["));
    }
    gameName = gameName.trim();

    Stage stage = Dialogs.createStudioDialogStage(DialogTemplateEditorUploadController.class, "dialog-template-editor-upload.fxml", Messages.get("cards.template_editor.cards_template_upload"));
    DialogTemplateEditorUploadController controller = (DialogTemplateEditorUploadController) stage.getUserData();
    controller.setData(stage, this, gameName);
    stage.showAndWait();
  }

  @FXML
  private void onExport(ActionEvent e) {
    CardTemplate cardTemplate = getSelectedCardTemplate();

    String url = client.getHighscoreCardTemplatesClient().getCardTemplateUrl(cardTemplate);
    try (BufferedInputStream in = new BufferedInputStream(URI.create(url).toURL().openStream())) {
      TableDialogs.download(stage, "template_" + cardTemplate.getName() + ".json", in);
    }
    catch (Exception ioe) {
      LOG.error("Cannot download template {}", cardTemplate.getName(), ioe);
      WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.cannot_download_template", cardTemplate.getName(), ioe.getMessage()));
    }
  }

  @FXML
  private void onCreate(ActionEvent e) {
    CardTemplate template = getSelectedCardTemplate();
    String gameName = gameRepresentation.get().getGameName();
    if (gameName.contains("(")) {
      gameName = gameName.substring(0, gameName.indexOf("("));
    }

    if (gameName.contains("[")) {
      gameName = gameName.substring(0, gameName.indexOf("["));
    }

    gameName = gameName.trim();

    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    String s = WidgetFactory.showInputDialog(stage, Messages.get("dialog.new_template"), Messages.get("dialog.enter_template_name"), Messages.get("dialog.enter_a_meaningful_name_that_describes_the"), Messages.get("msg.the_values_of_the_selected_template_will", template.getName()), gameName);
    if (!StringUtils.isEmpty(s) && !checkDuplicate(s)) {
      // never change the edited template: a pending save of it would create the new template a second time
      CardTemplate newTemplate;
      try {
        newTemplate = CardTemplate.fromJson(CardTemplate.class, template.toJson());
      }
      catch (Exception ex) {
        LOG.error("Failed to copy template: " + ex.getMessage(), ex);
        WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.creating_template_failed"), Messages.get("dialog.please_check_the_log_file_for_details"), Messages.get("msg.error", ex.getMessage()));
        return;
      }
      newTemplate.setName(s);
      newTemplate.setParentId(null);
      newTemplate.setId(null);
      newTemplate.setTemplateType(getSelectedTemplateType());
      JFXFuture.supplyAsync(() -> client.getHighscoreCardTemplatesClient().save(newTemplate))
          .thenAcceptLater(savedTemplate -> doOnCreate(savedTemplate))
          .onErrorLater(ex -> {
            LOG.error("Failed to create new template: " + ex.getMessage(), ex);
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.creating_template_failed"), Messages.get("dialog.please_check_the_log_file_for_details"), Messages.get("msg.error", ex.getMessage()));
          });
    }
  }

  public void doOnCreate(CardTemplate newTemplate) {
    // an imported template keeps the type of its file, so it may belong to another tab
    Tab templateTab = templateTypeToTab(newTemplate.getTemplateType());
    if (templateTab != null && templateTab != tabPane.getSelectionModel().getSelectedItem()) {
      tabPane.getSelectionModel().select(templateTab);
    }
    refreshTemplates(newTemplate);
    selectTemplateInCombo(newTemplate);
    // a table design of the table is replaced by the new template which is based on it, so no confirmation here
    assignTemplate(newTemplate);
  }

  @FXML
  private void onRename(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    CardTemplate cardTemplate = getSelectedCardTemplate();
    String s = WidgetFactory.showInputDialog(stage, Messages.get("dialog.rename_template"), Messages.get("dialog.enter_template_name"), Messages.get("dialog.enter_the_new_template_name"), null, cardTemplate.getName());
    if (!StringUtils.isEmpty(s)) {
      if (checkDuplicate(s)) {
        return;
      }

      String oldName = cardTemplate.getName();
      cardTemplate.setName(s);

      JFXFuture.supplyAsync(() -> client.getHighscoreCardTemplatesClient().save(cardTemplate))
          .thenAcceptLater(updatedTemplate -> {
            refreshTemplates(updatedTemplate);
            highscoreCardsController.doReload(false);
            //assignTemplate(updatedTemplate);
          })
          .onErrorLater(ex -> {
            cardTemplate.setName(oldName);
            LOG.error("Failed to rename template: " + ex.getMessage(), ex);
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.renaming_template_failed"), Messages.get("dialog.please_check_the_log_file_for_details"), Messages.get("msg.error", ex.getMessage()));
          });
    }
  }

  @FXML
  private void onDelete(ActionEvent e) {
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    CardTemplate cardTemplate = getSelectedCardTemplate();

    String title = Messages.get("cards.template_editor.delete_template");
    String button = Messages.get("common.delete");
    String msg1 = Messages.get("cards.template_editor.delete_template_confirm", cardTemplate.getName());
    String msg2 = Messages.get("cards.template_editor.assigned_tables_will_use_default");
    if (cardTemplate.isDefault()) {
      title = Messages.get("cards.template_editor.reset_template");
      button = Messages.get("dialog.reset");
      msg1 = Messages.get("cards.template_editor.reset_default_template_confirm");
      msg2 = Messages.get("cards.template_editor.default_template_will_reset");
    }
    else if (!cardTemplate.isTemplate()) {
      msg1 = Messages.get("cards.template_editor.delete_template_for_table_confirm", gameRepresentation.map(GameRepresentation::getGameDisplayName).orElse(""));
      // the server falls back to the template the design is based on
      CardTemplate parent = templateCombo.getItems().stream().filter(t -> t.getId().equals(cardTemplate.getParentId())).findFirst().orElse(null);
      msg2 = parent != null && !parent.isDefault() ?
          Messages.get("cards.template_editor.table_will_use_parent", parent.getName()) :
          Messages.get("cards.template_editor.table_will_use_default");
    }

    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, title, msg1, msg2, button);
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      cardTemplateSaveDebouncer.cancel(saveKey(cardTemplate));
      unsetTemplate();
      JFXFuture
          .runAsync(() -> client.getHighscoreCardTemplatesClient().deleteTemplate(cardTemplate.getId()))
          .thenLater(() -> {
            // the server has reassigned the tables of the deleted template, reload them with their new templates
            refreshTemplates(templates -> {
              loadTemplates(templates, null);
              highscoreCardsController.doReload(true);
            });
          })
          .onErrorLater(ex -> {
            // reload the editor, it was emptied for the deletion
            selectTable(this.gameRepresentation);
            LOG.error("Failed to delete template: " + ex.getMessage(), ex);
            WidgetFactory.showAlert(Studio.stage, Messages.get("dialog.template_deletion_failed"), Messages.get("dialog.please_check_the_log_file_for_details"), Messages.get("msg.error", ex.getMessage()));
          });
    }
  }

  /**
   * Applies the font to all templates of the selected tab. Table designs are not changed: they get the font of
   * their template when the layer is locked in the template, otherwise they keep their own font.
   */
  public void applyFontOnAllTemplates(Consumer<CardTemplate> font) {
    List<CardTemplate> items = client.getHighscoreCardTemplatesClient().getTemplates(getSelectedTemplateType())
        .stream().filter(CardTemplate::isTemplate).collect(Collectors.toList());
    for (CardTemplate item : items) {
      font.accept(item);
    }
    saveAllTemplates(items);
  }

  private void saveAllTemplates(List<CardTemplate> items) {
    ProgressDialog.createProgressDialog(new WaitNProgressModel<>(Messages.get("cards.template_editor.save_templates"), items,
        item -> Messages.get("cards.template_editor.saving_highscore_card_templates", item.getName()),
        item -> {
          client.getHighscoreCardTemplatesClient().save(item);
        }));
    WidgetFactory.showConfirmation(stage, Messages.get("dialog.update_finished"), Messages.get("msg.updated_templates", String.valueOf(items.size())));
    selectTable(this.gameRepresentation);
  }

  public CardTemplate getSelectedCardTemplate() {
    return this.templateBeanBinder.getBean();
  }

  public CardTemplateBinder getBeanBinder() {
    return templateBeanBinder;
  }

  private void unsetTemplate() {
    unloadDragBoxes();
    pendingTemplate = null;

    templateModeBtn.setDisable(true);
    cardModeBtn.setDisable(true);
    templateCombo.setDisable(true);

    createBtn.setDisable(true);
    deleteBtn.setDisable(true);
    renameBtn.setDisable(true);
    generateAllBtn.setDisable(true);
    generateWheelBtn.setDisable(true);
    generateBtn.setDisable(true);
    openImageBtn.setDisable(true);

    nagBarLabel.setText("");
    cardPreview.setData(null, 0, 0);
    previewStack.getChildren().remove(waitOverlay);
    previewStack.getChildren().add(waitOverlay);
  }

  private void setTemplate(CardTemplate cardTemplate) {
    if (!templateBeanBinder.hasResolution()) {
      // the positions cannot be converted without the resolution, loaded once the resolution is there
      pendingTemplate = cardTemplate;
      return;
    }
    pendingTemplate = null;
    try {
      // deselect any element if any
      unloadDragBoxes();


      templateModeBtn.setDisable(false);
      cardModeBtn.setDisable(false);
      templateCombo.setDisable(false);

      createBtn.setDisable(false);
      deleteBtn.setDisable(false); //cardTemplate.isDefault());
      renameBtn.setDisable(cardTemplate.isDefault() || !cardTemplate.isTemplate());

      // interrupt property changes
      templateBeanBinder.setPaused(true);

      // set the selected template on the TemplateBinder
      templateBeanBinder.setBean(cardTemplate, false);

      templateModeBtn.setSelected(cardTemplate.isTemplate());
      cardModeBtn.setSelected(!cardTemplate.isTemplate());

      refreshNagBar(cardTemplate, this.gameRepresentation);

      int cardWidth = templateBeanBinder.getWidth();
      int cardHeight = templateBeanBinder.getHeight();

      layerEditorOverlayController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorBackgroundController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorFrameController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorCanvasController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorTitleController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorTableNameController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorWheelController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorManufacturerController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorOtherMediaController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);
      layerEditorScoresController.setTemplate(cardTemplate, cardWidth, cardHeight, this.gameRepresentation);

      templateBeanBinder.setPaused(false);

      cardPreview.setTemplate(cardTemplate);
      refreshPreview(this.gameRepresentation);
    }
    catch (Exception e) {
      LOG.error("Failed to select {}: {}", cardTemplate, e.getMessage(), e);
    }
  }

  private void refreshNagBar(CardTemplate cardTemplate, Optional<GameRepresentation> gameRepresentation) {
    nagBar.setVisible(gameRepresentation.isPresent());
    if (gameRepresentation.isPresent()) {
      if (cardTemplate.isTemplate()) {
        nagBarLabel.setText(Messages.get("cards.designer.info_template", cardTemplate.getName()));
      }
      else {
        Optional<CardTemplate> parent = this.templateCombo.getItems().stream().filter(t -> t.getId().equals(cardTemplate.getParentId())).findFirst();
        if (parent.isEmpty()) {
          parent = this.templateCombo.getItems().stream().filter(t -> t.isDefault()).findFirst();
        }
        if (parent.isPresent()) {
          nagBarLabel.setText(Messages.get("cards.designer.info_custom", parent.get().getName()));
        }
        else {
          nagBarLabel.setText(Messages.get("cards.template_editor.no_default_template"));
        }
      }
    }
  }

  @FXML
  private void onGenerate() {
    if (this.gameRepresentation.isPresent()) {
      GameRepresentation game = this.gameRepresentation.get();
      if (getDesignMode().equals(DesignMode.highscoreCard)) {
        CardSettings cardSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.HIGHSCORE_CARD_SETTINGS, CardSettings.class);
        String targetScreen = cardSettings.getPopperScreen();
        if (StringUtils.isEmpty(targetScreen)) {
          WidgetFactory.showAlert(stage, Messages.get("dialog.not_target_screen_selected"), Messages.get("dialog.select_a_target_screen_in_the_preferences"));
          return;
        }
      }

      ProgressDialog.createProgressDialog(new DesignerGeneratorProgressModel(client, Messages.get("cards.template_editor.generating_media"), this.gameRepresentation.get(), getSelectedTemplateType()));
      refreshPreview(this.gameRepresentation);

      EventManager.getInstance().notifyTableChange(game.getId(), null);
    }
  }

  @FXML
  private void onGenerateWithConfirmationClick() {
    UISettings uiSettings = client.getPreferenceService().getJsonPreference(PreferenceNames.UI_SETTINGS, UISettings.class);
    if (uiSettings.isHideWheelIconGenerationConfirmation()) {
      onGenerate();
      return;
    }

    ConfirmationResult confirmationResult = WidgetFactory.showConfirmationWithCheckbox(stage, Messages.get("dialog.generate_wheel_icon"), Messages.get("dialog.generate_wheel_icon"), Messages.get("common.cancel"),
        Messages.get("msg.generate_wheel_icon_for_the_existing_wheel", this.gameRepresentation.get().getGameDisplayName()),
        Messages.get("dialog.select_the_checkbox_below_if_you_do"), Messages.get("dialog.do_not_show_again"), false);
    if (confirmationResult.isCancelClicked()) {
      return;
    }

    if (confirmationResult.isOkClicked()) {
      onGenerate();
    }

    if (confirmationResult.isChecked()) {
      uiSettings.setHideWheelIconGenerationConfirmation(true);
      client.getPreferenceService().setJsonPreference(uiSettings);
    }
  }

  private void refreshPreview(Optional<GameRepresentation> game) {
    if (game.isPresent()) {
      // change game, so empty and add the wait overlay
      // else full background reload
      if (!cardPreview.isForGame(game.get().getId())) {
        this.openImageBtn.setDisable(true);
        this.generateBtn.setDisable(true);
        this.generateAllBtn.setDisable(true);
        this.generateWheelBtn.setDisable(true);

        cardPreview.setData(null, CardResolution.HDReady.toWidth(), CardResolution.HDReady.toHeight());
        previewStack.getChildren().remove(waitOverlay);
        previewStack.getChildren().add(waitOverlay);
      }

      refreshOverlayBackgroundPreview();

      int requestId = ++previewRequestId;
      CardTemplate template = getSelectedCardTemplate();
      JFXFuture.supplyAsync(() -> client.getCardData(game.get(), template))
          .thenAcceptLater(cardData -> {
            if (requestId != previewRequestId) {
              // another table or template has been selected in the meantime
              return;
            }
            int cardWidth = templateBeanBinder.getWidth();
            int cardHeight = templateBeanBinder.getHeight();

            cardPreview.setData(cardData, cardWidth, cardHeight);

            previewStack.getChildren().remove(waitOverlay);
            this.openImageBtn.setDisable(false);
            this.generateBtn.setDisable(false);
            this.generateAllBtn.setDisable(false);
            this.generateWheelBtn.setDisable(false);
          });
    }
    else {
      previewRequestId++;
      this.openImageBtn.setDisable(true);
      this.generateBtn.setDisable(true);
      this.generateAllBtn.setDisable(true);
      this.generateWheelBtn.setDisable(true);
      mediaPlayerControl.setVisible(false);

      cardPreview.setData(null, CardResolution.HDReady.toWidth(), CardResolution.HDReady.toHeight());
    }
  }

  /**
   * The media must always be fitted to the card preview, otherwise the native size of the media
   * leaks into the layout of the preview.
   */
  private void applyPreviewSizeToMedia() {
    if (assetMediaPlayer == null) {
      return;
    }
    double w = previewWidth > 0 ? previewWidth : cardPreview.getWidth();
    double h = previewHeight > 0 ? previewHeight : cardPreview.getHeight();
    if (w > 0 && h > 0) {
      assetMediaPlayer.setMediaViewSize(w, h);
      assetMediaPlayer.requestLayout();
    }
  }

  private void refreshOverlayBackgroundPreview() {
    if (assetMediaPlayer != null) {
      assetMediaPlayer.disposeMedia();
    }
    mediaPlayerControl.setVisible(false);
    previewOverlayPanel.setVisible(false);

    CardTemplate template = getSelectedCardTemplate();
    if (this.gameRepresentation.isPresent() && template.isOverlayMode() && StringUtils.isNotEmpty(template.getOverlayScreen())) {
      JFXFuture.supplyAsync(() -> client.getFrontendService().getFrontendMedia(this.gameRepresentation.get().getId()))
          .thenAcceptLater(frontendMedia -> {
            VPinScreen overlayScreen = VPinScreen.valueOf(template.getOverlayScreen());
            if (Features.IS_STANDALONE) {
              overlayScreen = VpxMediaFiles.getStandaloneScreen(overlayScreen);
            }
            FrontendMediaItemRepresentation defaultMediaItem = frontendMedia.getDefaultMediaItem(overlayScreen);
            if (defaultMediaItem != null) {
              assetMediaPlayer = WidgetFactory.createAssetMediaPlayer(client, defaultMediaItem, true, false);
              assetMediaPlayer.addListener(this);
              applyPreviewSizeToMedia();
              previewOverlayPanel.setCenter(assetMediaPlayer);

              //images do not have a media player
              if (assetMediaPlayer.hasMediaPlayer()) {
                mediaPlayerControl.setVisible(true);
              }
              previewOverlayPanel.setVisible(true);
            }
          });
    }
    else if (template.getTransparentPercentage() > 0) {

      assetMediaPlayer = new AssetMediaPlayer() {
      };
      Region p = new Region() {
        @Override
        public boolean isResizable() {
          return false;
        }
      };
      Image backgroundImage = new Image(Studio.class.getResourceAsStream("transparent.png"));
      BackgroundImage myBI = new BackgroundImage(backgroundImage,
          BackgroundRepeat.REPEAT, BackgroundRepeat.REPEAT, BackgroundPosition.DEFAULT, BackgroundSize.DEFAULT);
      p.setBackground(new Background(myBI));
      assetMediaPlayer.setCenter(p);
      applyPreviewSizeToMedia();

      previewOverlayPanel.setCenter(assetMediaPlayer);
      previewOverlayPanel.setVisible(true);
    }
  }

  /**
   * The saves are debounced per template: switching to another table or template must not cancel a pending save
   */
  private static String saveKey(CardTemplate cardTemplate) {
    return "cardTemplate-" + cardTemplate.getId();
  }

  private void saveCardTemplate(CardTemplate cardTemplate) {
    cardTemplateSaveDebouncer.debounce(saveKey(cardTemplate), () -> {
      JFXFuture.runAsync(() -> client.getHighscoreCardTemplatesClient().save(cardTemplate))
          .thenLater(() -> {
            // only the preview of the template still edited needs a refresh
            if (getSelectedCardTemplate() == cardTemplate) {
              refreshPreview(this.gameRepresentation);
            }
          })
          .onErrorLater(e -> {
            LOG.error("Failed to save template: {}", e.getMessage(), e);
            WidgetFactory.showAlert(stage, Messages.get("common.error"), Messages.get("msg.failed_to_save_template", e.getMessage()));
          });
    }, 1000);
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    try {
      folderBtn.setVisible(SystemUtil.isFolderActionSupported());
      nagBarLabel.setText(Messages.get("common.loading"));

      Frontend frontend = client.getFrontendService().getFrontendCached();
      FrontendUtil.replaceName(folderBtn.getTooltip(), frontend);
      FrontendUtil.replaceName(stopBtn.getTooltip(), frontend);

      this.exportBtn.managedProperty().bind(this.exportBtn.visibleProperty());
      this.importBtn.managedProperty().bind(this.importBtn.visibleProperty());
      this.generateBtn.managedProperty().bind(this.generateBtn.visibleProperty());
      this.generateAllBtn.managedProperty().bind(this.generateAllBtn.visibleProperty());
      this.generateWheelBtn.managedProperty().bind(this.generateWheelBtn.visibleProperty());

      this.exportBtn.setVisible(Features.TEMPLATE_EDITOR_IMPORT_EXPORT);
      this.importBtn.setVisible(Features.TEMPLATE_EDITOR_IMPORT_EXPORT);

      this.deleteBtn.setDisable(true);
      this.renameBtn.setDisable(true);

      templateComboChangeListener = new TemplateComboChangeListener();
      templateCombo.valueProperty().addListener(templateComboChangeListener);

      // load overlay
      FXMLLoader loader = new FXMLLoader(WaitOverlayController.class.getResource("overlay-wait.fxml"));
      loader.setResources(Messages.getBundle());
      waitOverlay = loader.load();
      WaitOverlayController ctrl = loader.getController();
      ctrl.setLoadingMessage(Messages.get("cards.template_editor.loading_media"));

      SegmentedToggles.keepSelected(templateModeBtn, cardModeBtn);
      nagBar.managedProperty().bind(nagBar.visibleProperty());
      mediaPlayerControl.managedProperty().bind(mediaPlayerControl.visibleProperty());
      mediaPlayerControl.setVisible(false);

      previewStack.setBackground(createCanvasBackground());
      previewPanel.setBackground(Background.EMPTY);
      previewOverlayPanel.setBackground(Background.EMPTY);

      // Initialize bindings between CardTemplate and sidebar
      initBindings();

      // listener on tab selection
      this.tabPane.getSelectionModel().selectedItemProperty().addListener((ov, oldT, newT) -> {
        selectTab(newT);
      });
      selectTab(highscoreCardsTab);

      // the overlay media must never influence the size of the preview stack
      previewOverlayPanel.setMinSize(0, 0);
      previewOverlayPanel.setPrefSize(0, 0);

      // Resize handlers
      previewStack.widthProperty().addListener((obs, o, n) -> resizeCardPreview(n.doubleValue(), previewStack.getHeight(), true));
      previewStack.heightProperty().addListener((obs, o, n) -> resizeCardPreview(previewStack.getWidth(), n.doubleValue(), false));

      previewPanel.getChildren().add(cardPreview);

      // selector
      cardPreview.setOnMousePressed(e -> onDragboxEnter(e));
      previewPanel.setOnMousePressed(e -> onDragboxExit(e));

      // auto selection of layer on tabbed opening
      accordion.expandedPaneProperty().addListener((obs, o, n) -> {
        if (n != null) {
          CardLayer layer = titledPaneToLayer(n);
          loadDragBox(layer);
        }
      });

      cardModeBtn.getToggleGroup().selectedToggleProperty().addListener(new ChangeListener<Toggle>() {
        @Override
        public void changed(ObservableValue<? extends Toggle> observable, Toggle oldValue, Toggle newValue) {
          if (!templateBeanBinder.isPaused() && gameRepresentation.isPresent() && newValue != null) {
            Runnable revert = () -> {
              templateBeanBinder.setPaused(true);
              try {
                ((ToggleButton) oldValue).setSelected(true);
              }
              finally {
                templateBeanBinder.setPaused(false);
              }
            };
            if (newValue.equals(cardModeBtn)) {
              // create a new table design
              confirmAndAssign(null, revert);
            }
            else {
              // switch back to the template, this deletes the table design
              confirmAndAssign(templateCombo.getValue(), revert);
            }
          }
        }
      });
    }
    catch (Exception e) {
      LOG.error("Failed to initialize template editor: " + e.getMessage(), e);
    }
  }

  public TabPane getTabPane() {
    return tabPane;
  }

  public ToolBar getToolbar() {
    return toolbar;
  }

  public DesignMode getDesignMode() {
    Tab activeTab = tabPane.getSelectionModel().getSelectedItem();
    if (activeTab == null) {
      return DesignMode.highscoreCard;
    }
    else if (activeTab.equals(wheelsTab)) {
      return DesignMode.wheel;
    }
    else if (activeTab.equals(instructionCardsTab)) {
      return DesignMode.instructionCard;
    }

    return DesignMode.highscoreCard;
  }

  private void selectTab(Tab activeTab) {
    boolean wheelMode = activeTab.equals(wheelsTab);
    layerEditorScoresController.setEditorVisibility(!wheelMode);
    layerEditorWheelController.setEditorVisibility(!wheelMode);
    layerEditorOverlayController.setEditorVisibility(!wheelMode);
    layerEditorFrameController.setEditorVisibility(wheelMode);
    generateAllBtn.setVisible(!wheelMode);
    generateBtn.setVisible(!wheelMode);
    generateWheelBtn.setVisible(wheelMode);

    accordion.requestLayout();

    unsetTemplate();
    // the resolution of the new tab is unknown until loaded, templates selected meanwhile wait for it
    templateBeanBinder.setWidth(0);
    templateBeanBinder.setHeight(0);
    CardTemplateType templateType = getSelectedTemplateType();
    JFXFuture
        .supplyAsync(() -> client.getHighscoreCardsService().getCardResolution(templateType))
        .thenAcceptLater(res -> {
          if (templateType != getSelectedTemplateType()) {
            // tab switched again in the meantime
            return;
          }
          templateBeanBinder.setWidth(res.getFirst());
          templateBeanBinder.setHeight(res.get(1));
          // If the resolution changes, the preview must be adjusted
          resolutionLabel.setText(Messages.get("cards.designer.resolution", String.valueOf(res.getFirst()), String.valueOf(res.get(1))));
          resizeCardPreview(previewStack.getWidth(), previewStack.getHeight(), true);
          refreshBreadCrumb();
          if (pendingTemplate != null) {
            setTemplate(pendingTemplate);
          }
        });

    refreshTemplates(templates -> {
      loadTemplates(templates, null);
      highscoreCardsController.doReload(false);
    });
  }

  public CardTemplateType getSelectedTemplateType() {
    return tabToTemplateType(tabPane.getSelectionModel().getSelectedItem());
  }

  private CardTemplateType tabToTemplateType(Tab tab) {
    return tab == highscoreCardsTab ? CardTemplateType.HIGSCORE_CARD :
        tab == instructionCardsTab ? CardTemplateType.INSTRUCTIONS_CARD :
            tab == wheelsTab ? CardTemplateType.WHEEL :
                null;
  }

  @Nullable
  private Tab templateTypeToTab(@Nullable CardTemplateType templateType) {
    if (templateType == null) {
      return null;
    }
    return switch (templateType) {
      case HIGSCORE_CARD -> highscoreCardsTab;
      case INSTRUCTIONS_CARD -> instructionCardsTab;
      case WHEEL -> wheelsTab;
    };
  }

  private void initBindings() {
    try {
      templateBeanBinder = new CardTemplateBinder();
      templateBeanBinder.addListener((bean, key, value) -> {
        // refresh the preview immediately
        cardPreview.setTemplate((CardTemplate) bean);
        // and background save with debounce
        saveCardTemplate((CardTemplate) bean);
      });

      layerEditorOverlayController.initialize(this, accordion);
      layerEditorBackgroundController.initialize(this, accordion);
      layerEditorFrameController.initialize(this, accordion);
      layerEditorCanvasController.initialize(this, accordion);
      layerEditorTitleController.initialize(this, accordion);
      layerEditorTableNameController.initialize(this, accordion);
      layerEditorWheelController.initialize(this, accordion);
      layerEditorManufacturerController.initialize(this, accordion);
      layerEditorOtherMediaController.initialize(this, accordion);
      layerEditorScoresController.initialize(this, accordion);
    }
    catch (Exception e) {
      LOG.error("Error initializing highscore editor fields: {}", e.getMessage(), e);
    }
  }

  public void loadTemplates(List<CardTemplate> templates, CardTemplate selectedTemplate) {
    templateCombo.valueProperty().removeListener(templateComboChangeListener);
    List<CardTemplate> realTemplates = templates.stream().filter(t -> t.isTemplate()).collect(Collectors.toList());
    templateCombo.setItems(FXCollections.observableList(realTemplates));

    if (selectedTemplate != null) {
      templateCombo.setValue(selectedTemplate);
    }
    templateCombo.valueProperty().addListener(templateComboChangeListener);
  }

  public void refreshTemplates(CardTemplate selectedTemplate) {
    refreshTemplates(templates -> loadTemplates(templates, selectedTemplate));
  }

  private void refreshTemplates(Consumer<List<CardTemplate>> doAfter) {
    JFXFuture.supplyAsync(() -> client.getHighscoreCardTemplatesClient().getTemplates(getSelectedTemplateType()))
        .onErrorSupply(e -> {
          Platform.runLater(() -> WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.loading_templates_failed", e.getMessage())));
          return Collections.emptyList();
        })
        .thenAcceptLater(templates -> {
          doAfter.accept(templates);
        });
  }


  private void resizeCardPreview(double width, double height, boolean forceWidth) {
    try {
      int cardWidth = templateBeanBinder.getWidth();
      int cardHeight = templateBeanBinder.getHeight();
      // make sure the panel is full size always
      if (width > 0 && height > 0 && cardWidth > 0 && cardHeight > 0) {
        double aspectRatio = ((double) cardWidth) / cardHeight;

        Insets in1 = previewStack.getInsets();
        width -= in1.getRight() + in1.getLeft();
        height -= in1.getTop() + in1.getBottom();

        previewPanel.resizeRelocate(0, 0, width, height);

        Insets in2 = previewPanel.getInsets();
        width -= in2.getLeft() + in2.getRight();
        height -= in2.getTop() + in2.getBottom();

        // now adjust with aspect ratio and center in previewPanel
        double newWidth = width;
        double newHeight = height;
        double offSetX = 0;
        double offSetY = 0;
        if (forceWidth) {
          newHeight = newWidth / aspectRatio;
          if (newHeight > height) {
            newHeight = height;
            newWidth = height * aspectRatio;
            // constraint width and center horizontally
            offSetX = (width - newWidth) / 2;
          }
          else {
            offSetY = (height - newHeight) / 2;
          }
        }
        else {
          newWidth = newHeight * aspectRatio;
          if (newWidth > width) {
            newWidth = width;
            newHeight = width / aspectRatio;
            // constraint width and center horizontally
            offSetY = (height - newHeight) / 2;
          }
          else {
            offSetX = (width - newWidth) / 2;
          }
        }
        cardPreview.resizeRelocate(offSetX, offSetY, newWidth, newHeight);

        // in case dragboxes was here, deselect it
        unloadDragBoxes();

        Rectangle cliprect = new Rectangle(newWidth, newHeight);
        cardPreview.setClip(cliprect);

        // also resize the media within the preview
        previewWidth = newWidth;
        previewHeight = newHeight;
        applyPreviewSizeToMedia();
      }
    }
    catch (Exception e) {
      LOG.error("Template resizing failed: {}", e.getMessage(), e);
    }
  }

  /**
   * Black background of the design area, the bottom corners follow the tile
   */
  private static Background createCanvasBackground() {
    return new Background(new BackgroundFill(Color.web(ThemeColors.BLACK), new CornerRadii(0, 0, 6, 6, false), Insets.EMPTY));
  }

  //------------------------------------------- SELECTION ---

  public void onDragboxEnter(MouseEvent me) {
    CardLayer layer = cardPreview.selectCardLayer(me.getX(), me.getY());
    if (layer != null) {
      LayerEditorBaseController controller = layerToController(layer);
      if (controller != null && controller.isNotLocked()) {
        // expanding the pane will make the layer selected
        if (!controller.expandSettingsPane()) {
          // if already expanded, just select the layer
          loadDragBox(layer);
        }
        me.consume();
      }
    }
  }

  public void onDragboxExit(MouseEvent e) {
    unloadDragBoxes();
    e.consume();
  }

  private void unloadDragBoxes() {
    // first delete previous boxes
    for (PositionResizer dragBox : dragBoxes) {
      dragBox.removeFromPane(cardPreview);

      if (dragBox.getUserData() instanceof CardLayer) {
        CardLayer layer = (CardLayer) dragBox.getUserData();
        layerToController(layer).unbindDragBox(dragBox);
      }
    }
    dragBoxes.clear();
  }


  private void loadDragBox(CardLayer layer) {
    // make sure first old draggbox is unselected
    unloadDragBoxes();
    if (layer != null) {

      // The canvas box
      PositionResizer dragBox = new PositionResizer();

      int cardWidth = templateBeanBinder.getWidth();
      int cardHeight = templateBeanBinder.getHeight();
      double zoomX = cardPreview.getWidth() / cardWidth;
      double WIDTH = cardPreview.getWidth() / zoomX;
      double zoomY = cardPreview.getHeight() / cardHeight;
      double HEIGHT = cardPreview.getHeight() / zoomY;

      // keep the order of setters !
      dragBox.setZoomX(zoomX);
      dragBox.setZoomY(zoomY);

      // rounded, a truncation (666.9999 -> 666) would move the layer by one pixel on every selection
      dragBox.setWidth((int) Math.round(layer.getWidth() / zoomX));
      dragBox.setHeight((int) Math.round(layer.getHeight() / zoomY));
      dragBox.setX((int) Math.round(layer.getLocX() / zoomX));
      dragBox.setY((int) Math.round(layer.getLocY() / zoomY));

      // call this once width and height have been set
      dragBox.setBounds(0, 0, (int) WIDTH, (int) HEIGHT);
      dragBox.setAcceptOutsidePart(true, 50);

      LayerEditorBaseController controller = layerToController(layer);
      dragBox.setCaption(controller.getLayerName());
      controller.bindDragBox(dragBox);
      dragBox.setUserData(layer);

      dragBox.addToPane(cardPreview);
      dragBox.select();
      dragBoxes.add(dragBox);
    }
  }

  public void selectLayer(LayerEditorBaseController controller) {
    if (controller.isNotLocked()) {
      // expanding the pane will make the layer selected
      if (!controller.expandSettingsPane()) {
        // if already expanded, just select the layer
        CardLayer layer = controllerToLayer(controller);
        loadDragBox(layer);
      }
    }
  }

  public void deselectLayer(LayerEditorBaseController controller) {
    for (Iterator<PositionResizer> iter = dragBoxes.iterator(); iter.hasNext(); ) {
      PositionResizer dragBox = iter.next();
      if (dragBox.getUserData() instanceof CardLayer) {
        CardLayer layer = (CardLayer) dragBox.getUserData();
        LayerEditorBaseController associatedController = layerToController(layer);
        if (associatedController == controller) {
          dragBox.removeFromPane(cardPreview);
          associatedController.unbindDragBox(dragBox);
          iter.remove();
        }
      }
    }
  }

  public <T extends CardLayer> T getLayer(Class<T> clazz) {
    for (CardLayer cardLayer : cardPreview.getLayers()) {
      if (cardLayer.getClass().equals(clazz)) {
        @SuppressWarnings("unchecked")
        T cardLayerT = (T) cardLayer;
        return cardLayerT;
      }
    }
    return null;
  }

  protected CardLayer titledPaneToLayer(TitledPane pane) {
    CardTemplate template = getSelectedCardTemplate();

    if (layerEditorOverlayController.getSettingsPane() == pane) {
      return null;
    }
    else if (layerEditorBackgroundController.getSettingsPane() == pane && template.isRenderBackground()) {
      return null;
    }
    else if (layerEditorFrameController.getSettingsPane() == pane && template.isRenderFrame()) {
      return null;      // do not return the layer as it is not selectable
    }
    else if (layerEditorCanvasController.getSettingsPane() == pane && template.isRenderCanvas()) {
      return getLayer(CardLayerCanvas.class);
    }
    else if (layerEditorTitleController.getSettingsPane() == pane && template.isRenderTitle()) {
      return getLayer(CardLayerTitle.class);
    }
    else if (layerEditorTableNameController.getSettingsPane() == pane && template.isRenderTableName()) {
      return getLayer(CardLayerTableName.class);
    }
    else if (layerEditorWheelController.getSettingsPane() == pane && template.isRenderWheelIcon()) {
      return getLayer(CardLayerWheel.class);
    }
    else if (layerEditorManufacturerController.getSettingsPane() == pane && template.isRenderManufacturerLogo()) {
      return getLayer(CardLayerManufacturer.class);
    }
    else if (layerEditorOtherMediaController.getSettingsPane() == pane && template.isRenderOtherMedia()) {
      return getLayer(CardLayerOtherMedia.class);
    }
    else if (layerEditorScoresController.getSettingsPane() == pane && template.isRenderScores()) {
      return getLayer(CardLayerScores.class);
    }
    return null;
  }

  protected LayerEditorBaseController layerToController(CardLayer layer) {
    if (layer instanceof CardLayerBackground) {
      if (templateBeanBinder.getBean().isRenderFrame()) {
        return layerEditorFrameController;
      }
      else {
        return layerEditorBackgroundController;
      }
    }
    else if (layer instanceof CardLayerFrame) {
      return layerEditorFrameController;
    }
    else if (layer instanceof CardLayerCanvas) {
      return layerEditorCanvasController;
    }
    else if (layer instanceof CardLayerTitle) {
      return layerEditorTitleController;
    }
    else if (layer instanceof CardLayerTableName) {
      return layerEditorTableNameController;
    }
    else if (layer instanceof CardLayerWheel) {
      return layerEditorWheelController;
    }
    else if (layer instanceof CardLayerManufacturer) {
      return layerEditorManufacturerController;
    }
    else if (layer instanceof CardLayerOtherMedia) {
      return layerEditorOtherMediaController;
    }
    else if (layer instanceof CardLayerScores) {
      return layerEditorScoresController;
    }
    //else
    throw new RuntimeException("CardLayer not mapped");
  }

  private CardLayer controllerToLayer(LayerEditorBaseController controller) {
    for (CardLayer layer : cardPreview.getLayers()) {
      if (layerToController(layer) == controller) {
        return layer;
      }
    }
    return null;
  }

  //-----------------------------------------

  /**
   * Null when the games should receive a custom template
   *
   * @param cardTemplate
   */
  private void assignTemplate(@Nullable CardTemplate cardTemplate) {
    if (cardTemplate != null && !cardTemplate.isTemplate()) {
      // OLE should never happen but just in case
      return;
    }
    List<GameRepresentation> selection = highscoreCardsController.getSelections();

    if (cardTemplate == null) {
      CardTemplate baseTemplate = templateCombo.getValue();
      if (baseTemplate == null) {
        baseTemplate = client.getHighscoreCardTemplatesClient().getDefaultTemplate(getSelectedTemplateType());
      }
      ProgressDialog.createProgressDialog(new TemplateAssigmentProgressModel(selection, baseTemplate, true, getSelectedTemplateType()));
    }
    else {
      ProgressDialog.createProgressDialog(new TemplateAssigmentProgressModel(selection, cardTemplate, false, getSelectedTemplateType()));
    }
  }

  public void setCardsController(HighscoreCardsController highscoreCardsController) {
    this.highscoreCardsController = highscoreCardsController;
  }

  public void selectTable(Optional<GameRepresentation> gameRepresentation) {
    this.gameRepresentation = gameRepresentation;
    dataManagerBtn.setDisable(gameRepresentation.isEmpty());
    assetManagerBtn.setDisable(gameRepresentation.isEmpty());
    this.refreshBreadCrumb();
    if (this.gameRepresentation.isPresent()) {
      GameRepresentation game = gameRepresentation.get();
      CardTemplateType templateType = getSelectedTemplateType();
      JFXFuture.supplyAllAsync(
              () -> client.getHighscoreCardTemplatesClient().getCardTemplateForGame(game, templateType),
              () -> client.getHighscoreCardTemplatesClient().getBaseCardTemplateForGame(game, templateType)
          )
          .thenAcceptLater(objs -> {
            // ignore the result when another table or tab has been selected in the meantime
            if (templateType != getSelectedTemplateType() || this.gameRepresentation.isEmpty() || this.gameRepresentation.get().getId() != game.getId()) {
              return;
            }
            CardTemplate template = (CardTemplate) objs[0];
            if (template != null) {
              CardTemplate baseTemplate = (CardTemplate) objs[1];
              selectTemplateInCombo(baseTemplate);
              setTemplate(template);
            }
          });
    }
    else {
      // without a table, a template can neither be assigned nor edited
      templateCombo.setDisable(true);
      templateModeBtn.setDisable(true);
      cardModeBtn.setDisable(true);
      createBtn.setDisable(true);
      renameBtn.setDisable(true);
      deleteBtn.setDisable(true);
      refreshPreview(Optional.empty());
    }
  }

  public void refreshBreadCrumb() {
    List<String> breadcrumb = new ArrayList<>();
    breadcrumb.add(Messages.get("navigation.designer"));
    CardTemplateType templateType = getSelectedTemplateType();
    if (CardTemplateType.WHEEL.equals(templateType)) {
      breadcrumb.add(Messages.get("navigation.wheel_designer"));
    }
    else if (CardTemplateType.INSTRUCTIONS_CARD.equals(templateType)) {
      breadcrumb.add(Messages.get("cards.template_editor.instruction_cards"));
    }
    else {
      breadcrumb.add(Messages.get("cards.template_editor.highscore_cards"));
    }

    if (this.gameRepresentation.isPresent()) {
      breadcrumb.add(this.gameRepresentation.get().getGameDisplayName());
    }

    NavigationController.setBreadCrumb(breadcrumb);
  }

  private void selectTemplateInCombo(CardTemplate template) {
    templateCombo.valueProperty().removeListener(templateComboChangeListener);
    templateCombo.setValue(template);
    templateCombo.valueProperty().addListener(templateComboChangeListener);
  }

  //-------------- MediaPlayerListener
  @Override
  public void onReady(Media media) {
  }

  @Override
  public void onDispose() {
  }

  /**
   * Assigns the template to all selected tables, null creates a new table design based on the selected template.
   * Asks for a confirmation first when existing table designs of the selected tables would be deleted or replaced.
   */
  private void confirmAndAssign(@Nullable CardTemplate template, Runnable onCancel) {
    List<GameRepresentation> selection = new ArrayList<>(highscoreCardsController.getSelections());
    if (selection.isEmpty()) {
      onCancel.run();
      return;
    }
    CardTemplateType templateType = getSelectedTemplateType();
    JFXFuture.supplyAsync(() -> selection.stream()
            .filter(game -> {
              CardTemplate existing = client.getHighscoreCardTemplatesClient().getCardTemplateForGame(game, templateType);
              return existing != null && !existing.isTemplate();
            })
            .collect(Collectors.toList()))
        .thenAcceptLater(customGames -> {
          if (!customGames.isEmpty()) {
            String header;
            String details;
            if (selection.size() == 1 && template != null) {
              header = Messages.get("msg.apply_the_template_to_the_table", template.getName(), selection.getFirst().getGameDisplayName());
              details = Messages.get("dialog.this_will_delete_the_existing_custom_template");
            }
            else if (template != null) {
              header = Messages.get("cards.designer.confirm_apply_template", template.getName(), String.valueOf(selection.size()));
              details = Messages.get("cards.designer.confirm_apply_template_details", toNameList(customGames));
            }
            else {
              header = Messages.get("cards.designer.confirm_custom", String.valueOf(selection.size()));
              details = Messages.get("cards.designer.confirm_custom_details", toNameList(customGames));
            }
            Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, header, details);
            if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
              onCancel.run();
              return;
            }
          }
          unsetTemplate();
          assignTemplate(template);
        })
        .onErrorLater(e -> {
          LOG.error("Failed to check the table designs of the selection: {}", e.getMessage(), e);
          onCancel.run();
        });
  }

  private static String toNameList(List<GameRepresentation> games) {
    int max = 10;
    String names = games.stream().limit(max).map(GameRepresentation::getGameDisplayName).collect(Collectors.joining(", "));
    if (games.size() > max) {
      names += ", \u2026";
    }
    return names;
  }

  class TemplateComboChangeListener implements ChangeListener<CardTemplate> {
    @Override
    public void changed(ObservableValue<? extends CardTemplate> observable, CardTemplate oldValue, CardTemplate newValue) {
      if (newValue == null) {
        return;
      }
      if (gameRepresentation.isEmpty()) {
        // nothing to assign the template to
        selectTemplateInCombo(oldValue);
        return;
      }
      confirmAndAssign(newValue, () -> selectTemplateInCombo(oldValue));
    }
  }
}
