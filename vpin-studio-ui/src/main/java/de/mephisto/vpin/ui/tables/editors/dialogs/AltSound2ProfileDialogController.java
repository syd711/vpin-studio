package de.mephisto.vpin.ui.tables.editors.dialogs;

import de.mephisto.vpin.commons.fx.DialogController;
import de.mephisto.vpin.restclient.altsound.*;
import javafx.collections.FXCollections;
import javafx.event.ActionEvent;
import javafx.fxml.FXML;
import javafx.fxml.Initializable;
import javafx.scene.control.*;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.net.URL;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Map;
import java.util.ResourceBundle;

public class AltSound2ProfileDialogController implements Initializable, DialogController {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @FXML
  private Label profileIdLabel;

  @FXML
  private ComboBox<String> sampleCombo;

  @FXML
  private Label musicLabel;

  @FXML
  private Label calloutLabel;

  @FXML
  private Label sfxLabel;

  @FXML
  private Label soloLabel;

  @FXML
  private Label overlayLabel;

  @FXML
  private Slider musicSlider;

  @FXML
  private Slider calloutSlider;

  @FXML
  private Slider sfxSlider;

  @FXML
  private Slider soloSlider;

  @FXML
  private Slider overlaySlider;

  @FXML
  private CheckBox musicCheckbox;

  @FXML
  private CheckBox calloutCheckbox;

  @FXML
  private CheckBox sfxCheckbox;

  @FXML
  private CheckBox soloCheckbox;

  @FXML
  private CheckBox overlayCheckbox;

  @FXML
  private Button saveBtn;

  private final Map<AltSound2SampleType, Channel> channels = new EnumMap<>(AltSound2SampleType.class);
  private boolean editing;
  private AltSound2DuckingProfile editorProfile;
  private AltSound altSound;

  @FXML
  private void onSaveClick(ActionEvent e) {
    //no action needed since we already have a full copy
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @FXML
  private void onCancelClick(ActionEvent e) {
    editorProfile = null;
    Stage stage = (Stage) ((Button) e.getSource()).getScene().getWindow();
    stage.close();
  }

  @Override
  public void initialize(URL url, ResourceBundle resourceBundle) {
    editorProfile = new AltSound2DuckingProfile();
    channels.put(AltSound2SampleType.music, new Channel(musicCheckbox, musicSlider, musicLabel));
    channels.put(AltSound2SampleType.callout, new Channel(calloutCheckbox, calloutSlider, calloutLabel));
    channels.put(AltSound2SampleType.sfx, new Channel(sfxCheckbox, sfxSlider, sfxLabel));
    channels.put(AltSound2SampleType.solo, new Channel(soloCheckbox, soloSlider, soloLabel));
    channels.put(AltSound2SampleType.overlay, new Channel(overlayCheckbox, overlaySlider, overlayLabel));

    channels.forEach((sampleType, channel) -> channel.slider().valueProperty().addListener((observableValue, number, t1) -> {
      AltSoundDuckingProfileValue value = editorProfile != null ? editorProfile.getProfileValue(sampleType) : null;
      if (value != null) {
        channel.label().setText(String.valueOf(t1.intValue()));
        value.setVolume(t1.intValue());
      }
    }));

    sampleCombo.setItems(FXCollections.observableList(AltSound2SampleType.toProfilesStringValues()));
    sampleCombo.valueProperty().addListener((observableValue, s, t1) -> {
      if (!editing) {
        createProfile(AltSound2SampleType.valueOf(t1.toLowerCase()));
      }
    });
  }

  /**
   * A new profile with the next free id for the selected sample type.
   */
  private void createProfile(AltSound2SampleType sampleType) {
    int profileId = 1;
    while (altSound.getProfile(sampleType, profileId) != null) {
      profileId++;
    }

    editorProfile.setType(sampleType);
    editorProfile.setId(profileId);
    editorProfile.setValues(new ArrayList<>());
    profileIdLabel.setText(String.valueOf(profileId));
    saveBtn.setDisable(false);
    refreshChannels();
  }

  @Override
  public void onDialogCancel() {
    editorProfile = null;
  }

  public void setProfile(AltSound altSound, AltSound2DuckingProfile profile) {
    this.altSound = altSound;
    this.editing = profile != null;

    if (profile != null) {
      // a working copy, so that nothing is changed on cancel
      this.editorProfile.setType(profile.getType());
      this.editorProfile.setId(profile.getId());
      this.editorProfile.setValues(new ArrayList<>());
      profile.getValues().forEach(value -> this.editorProfile.addProfileValue(value.getSampleType(), value.getVolume()));
      this.sampleCombo.setValue(profile.getType().name().toUpperCase());
      this.profileIdLabel.setText(String.valueOf(profile.getId()));
      this.sampleCombo.setDisable(true);
    }
    else {
      this.profileIdLabel.setText("-");
      this.saveBtn.setDisable(true);
    }
    refreshChannels();
  }

  /**
   * Only the volumes of the sample types that are ducked by the type of the profile can be changed.
   */
  private void refreshChannels() {
    AltSound2Group group = editorProfile.getType() != null ? altSound.getGroup(editorProfile.getType()) : null;
    if (group != null) {
      group.getDucks().forEach(duck -> editorProfile.addProfileValue(duck, AltSound2DuckingProfile.DEFAULT_VOLUME));
    }

    channels.forEach((sampleType, channel) -> {
      AltSoundDuckingProfileValue value = editorProfile.getProfileValue(sampleType);
      channel.checkBox().setSelected(value != null);
      channel.slider().setDisable(value == null);
      channel.label().setDisable(value == null);
      if (value != null) {
        channel.slider().setValue(value.getVolume());
        channel.label().setText(String.valueOf(value.getVolume()));
      }
      else {
        channel.label().setText("-");
      }
    });
  }

  private record Channel(CheckBox checkBox, Slider slider, Label label) {
  }

  public AltSound2DuckingProfile editingFinished() {
    return editorProfile;
  }
}
