package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.commons.utils.WidgetFactory;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardTemplateType;
import de.mephisto.vpin.restclient.cards.CardTemplateVersionException;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.ProgressResultModel;
import de.mephisto.vpin.ui.util.UploadProgressModel;
import javafx.application.Platform;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import de.mephisto.vpin.commons.utils.i18n.Messages;

public class DialogTemplateEditorUploadProgressModel extends UploadProgressModel {
  private final static Logger LOG = LoggerFactory.getLogger(DialogTemplateEditorUploadProgressModel.class);

  private final String templateName;
  private final CardTemplateType templateType;

  public DialogTemplateEditorUploadProgressModel(String title, File file, String templateName, CardTemplateType templateType) {
    super(file, title);
    this.templateName = templateName;
    this.templateType = templateType;
  }

  @Override
  public void processNext(ProgressResultModel progressResultModel, File next) {
    try {
      CardTemplate newTemplate = Studio.client.getHighscoreCardTemplatesClient().uploadTemplate(templateName, templateType, next);
      if (newTemplate != null) {
        progressResultModel.addProcessed(newTemplate);
      }
      else {
        progressResultModel.addError();
      }
    }
    catch (CardTemplateVersionException e) {
      progressResultModel.addError();
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.cards_template_newer_version"));
      });
    }
    catch (Exception e) {
      LOG.error("template upload failed: " + e.getMessage(), e);
      Platform.runLater(() -> {
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("msg.cards_template_upload_failed", e.getMessage()));
      });
    }
  }
}
