package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.util.PositionResizer;
import javafx.fxml.FXML;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ColorPicker;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.Optional;

import static de.mephisto.vpin.ui.Studio.stage;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class LayerEditorTableNameController extends LayerEditorBaseController {

  @FXML
  private Label tableFontLabel;

  @FXML
  private CheckBox tableUseDefaultColor;
  @FXML
  private VBox tableColorBox;
  @FXML
  private ColorPicker tableFontColorSelector;

  @FXML
  private CheckBox tableUseVpsNameCheckbox;
  @FXML
  private HBox tableRenderManufacturerBox;
  @FXML
  private HBox tableRenderYearBox;
  @FXML
  private CheckBox tableRenderManufacturerCheckbox;
  @FXML
  private CheckBox tableRenderYearCheckbox;

  @FXML
  private void onFontTableSelect() {
    CardTemplateBinder templateBeanBinder = templateEditorController.getBeanBinder();
    templateBeanBinder.openFontSelector("table", tableFontLabel);
  }

  @FXML
  private void onFontTableApplyAll() {
    Optional<ButtonType> result = WidgetFactory.showConfirmation(stage, Messages.get("dialog.apply_to_all"), Messages.get("dialog.apply_selected_font_settings_to_all_templates"));
    if (result.isPresent() && result.get().equals(ButtonType.OK)) {
      CardTemplate selection = templateEditorController.getSelectedCardTemplate();
      templateEditorController.applyFontOnAllTemplates(item -> {
        item.setTableFontName(selection.getTableFontName());
        item.setTableFontSize(selection.getTableFontSize());
        item.setTableFontStyle(selection.getTableFontStyle());
      });
    }
  }

  public void setTemplate(CardTemplate cardTemplate, int cardWidth, int cardHeight, Optional<GameRepresentation> game) {
    setIconVisibility(cardTemplate.isRenderTableName());
    setIconLock(cardTemplate.isLockTableName(), cardTemplate.isTemplate());

    CardTemplateBinder.setFontLabel(tableFontLabel, cardTemplate, "table");
    tableUseVpsNameCheckbox.setSelected(cardTemplate.isTableUseVpsName());
    tableRenderManufacturerCheckbox.setSelected(cardTemplate.isTableRenderManufacturer());
    tableRenderYearCheckbox.setSelected(cardTemplate.isTableRenderYear());

    tableUseDefaultColor.setSelected(cardTemplate.isTableUseDefaultColor());
    CardTemplateBinder.setColorPickerValue(tableFontColorSelector, cardTemplate, "tableColor");

    positionController.setTemplate("table", cardTemplate, cardWidth, cardHeight, true);
  }

  @Override
  public void initBindings(CardTemplateBinder templateBeanBinder) {
    bindVisibilityIcon(templateBeanBinder, "renderTableName");
    bindLockIcon(templateBeanBinder, "lockTableName");

    templateBeanBinder.bindCheckbox(tableUseVpsNameCheckbox, "tableUseVpsName");
    tableUseVpsNameCheckbox.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      tableRenderManufacturerBox.setDisable(!t1);
      tableRenderYearBox.setDisable(!t1);
    });
    tableRenderManufacturerBox.setDisable(true);
    tableRenderYearBox.setDisable(true);

    templateBeanBinder.bindCheckbox(tableRenderManufacturerCheckbox, "tableRenderManufacturer");
    templateBeanBinder.bindCheckbox(tableRenderYearCheckbox, "tableRenderYear");

    templateBeanBinder.bindCheckbox(tableUseDefaultColor, "tableUseDefaultColor");
    tableUseDefaultColor.selectedProperty().addListener((observableValue, aBoolean, t1) -> {
      tableColorBox.setDisable(t1);
    });
    templateBeanBinder.bindColorPicker(tableFontColorSelector, "tableColor");

    positionController.initBindings("table", templateBeanBinder, true);
  }

  @Override
  public void bindDragBox(PositionResizer dragBox) {
    positionController.bindDragBox(dragBox);
  }
  @Override
  public void unbindDragBox(PositionResizer dragBox) {
    positionController.unbindDragBox(dragBox);
  }

}
