package de.mephisto.vpin.ui.cards.panels;

import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.games.GameRepresentation;
import de.mephisto.vpin.ui.util.PositionResizer;
import javafx.collections.FXCollections;
import javafx.fxml.FXML;
import javafx.scene.control.ComboBox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

import static de.mephisto.vpin.ui.Studio.Features;

public class LayerEditorOverlayController extends LayerEditorBaseController {

  @FXML
  private ComboBox<String> screensComboBox;


  public void setTemplate(CardTemplate cardTemplate, int cardWidth, int cardHeight, Optional<GameRepresentation> game) {
    setIconVisibility(cardTemplate.isOverlayMode());
    setIconLock(cardTemplate.isLockOverlay(), cardTemplate.isTemplate());

    String overlayScreen = templateEditorController.getBeanBinder().getBean().getOverlayScreen();
    if (Features.IS_STANDALONE && VPinScreen.Menu.name().equals(overlayScreen)) {
      overlayScreen = VPinScreen.DMD.name();
    }
    screensComboBox.setValue(overlayScreen);
  }

  public void initBindings(CardTemplateBinder templateBeanBinder) {
    bindVisibilityIcon(templateBeanBinder, "overlayMode");
    bindLockIcon(templateBeanBinder, "lockOverlay");

    List<VPinScreen> VPinScreens = new ArrayList<>(Arrays.asList(VPinScreen.values()));
    VPinScreens.remove(VPinScreen.Audio);
    VPinScreens.remove(VPinScreen.AudioLaunch);
    VPinScreens.remove(VPinScreen.GameInfo);
    VPinScreens.remove(VPinScreen.GameHelp);
    // there is no FullDMD screen in Standalone mode, its media is shown on the score view (DMD)
    VPinScreens.remove(Features.IS_STANDALONE ? VPinScreen.Menu : VPinScreen.DMD);
    VPinScreens.remove(VPinScreen.Logo);
    VPinScreens.remove(VPinScreen.Wheel);
    VPinScreens.remove(VPinScreen.Other2);
    VPinScreens.remove(VPinScreen.PlayField);
    VPinScreens.remove(VPinScreen.Loading);
    screensComboBox.setItems(FXCollections.observableList(VPinScreens.stream().map(p -> p.name()).collect(Collectors.toList())));

    templateBeanBinder.bindComboBox(screensComboBox, "overlayScreen");
  }

  @Override
  public void bindDragBox(PositionResizer dragBox) {
  }

  @Override
  public void unbindDragBox(PositionResizer dragBox) {
  }
}
