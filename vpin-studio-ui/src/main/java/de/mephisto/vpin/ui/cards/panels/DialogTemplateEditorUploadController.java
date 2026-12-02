package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.ui.tables.dialogs.BaseUploadController;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.fxml.FXML;
import javafx.scene.control.TextField;
import javafx.stage.Stage;
import org.apache.commons.lang3.StringUtils;

public class DialogTemplateEditorUploadController extends BaseUploadController {

  @FXML
  private TextField templateNameField;

  private TemplateEditorController controller;

  public DialogTemplateEditorUploadController() {
    super(AssetType.CARD_ASSET, true, false, "json", "zip", "7z", "rar");
  }

  public void setData(Stage stage, TemplateEditorController controller, String gameName) {
    super.stage = stage;
    this.controller = controller;
    templateNameField.setText(gameName);
  }


  @Override
  protected UploadProgressModel createUploadModel() {
    String templateName = templateNameField.getText();
    if (StringUtils.isEmpty(templateName) || controller.checkDuplicate(templateName)) {
      return null;
    }
    // else
    return new DialogTemplateEditorUploadProgressModel(Messages.get("dialog.upload_cfg"), getSelection(), templateName, controller.getSelectedTemplateType());
  }

  @Override
  protected void onUploadDone(ProgressResultModel result) {
    if (result.isSuccess()) {
      CardTemplate newTemplate = result.getFirstTypedResult();
      controller.doOnCreate(newTemplate);
    }
  }

}
