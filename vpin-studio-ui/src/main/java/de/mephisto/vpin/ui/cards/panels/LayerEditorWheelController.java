package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.util.PositionResizer;
import javafx.fxml.FXML;
import javafx.scene.control.Spinner;

import java.util.Optional;

public class LayerEditorWheelController extends LayerEditorBaseController {

  @FXML
  private Spinner<Integer> wheelSizeSpinner;
  @FXML
  private Spinner<Integer> wheelImageXSpinner;
  @FXML
  private Spinner<Integer> wheelImageYSpinner;

  public void setTemplate(CardTemplate cardTemplate, int cardWidth, int cardHeight, Optional<GameRepresentation> game) {
    setIconVisibility(cardTemplate.isRenderWheelIcon());
    setIconLock(cardTemplate.isLockWheelIcon(), cardTemplate.isTemplate());

    LayerSubEditorPositionController.setValue(wheelSizeSpinner, cardTemplate, "wheelSize", cardWidth);
    LayerSubEditorPositionController.setValue(wheelImageXSpinner, cardTemplate, "wheelX", cardWidth);
    LayerSubEditorPositionController.setValue(wheelImageYSpinner, cardTemplate, "wheelY", cardHeight);
  }

  @Override
  public void initBindings(CardTemplateBinder templateBeanBinder) {
    bindVisibilityIcon(templateBeanBinder, "renderWheelIcon");
    bindLockIcon(templateBeanBinder, "lockWheelIcon");

    LayerSubEditorPositionController.bindSpinner(wheelSizeSpinner, "wheelSize", templateBeanBinder, 0, 1920, true);
    LayerSubEditorPositionController.bindSpinner(wheelImageXSpinner, "wheelX", templateBeanBinder, 0, 1920, true);
    LayerSubEditorPositionController.bindSpinner(wheelImageYSpinner, "wheelY", templateBeanBinder, 0, 1920, false);
  }

  @Override
  public void bindDragBox(PositionResizer dragBox) {
    // force aspect ratio of 1 for Wheel
    dragBox.setAspectRatio(1.0);

    LayerSubEditorPositionController.bindSpinner(wheelImageXSpinner, dragBox.xProperty(), dragBox.xMinProperty(), dragBox.xMaxProperty());
    LayerSubEditorPositionController.bindSpinner(wheelImageYSpinner, dragBox.yProperty(), dragBox.yMinProperty(), dragBox.yMaxProperty());
    LayerSubEditorPositionController.bindSpinner(wheelSizeSpinner, dragBox.widthProperty(), dragBox.widthMinProperty(), dragBox.widthMaxProperty());
  }
  @Override
  public void unbindDragBox(PositionResizer dragBox) {
    LayerSubEditorPositionController.unbindSpinner(wheelImageXSpinner, dragBox.xProperty());
    LayerSubEditorPositionController.unbindSpinner(wheelImageYSpinner, dragBox.yProperty());
    LayerSubEditorPositionController.unbindSpinner(wheelSizeSpinner, dragBox.widthProperty());
  }
}
