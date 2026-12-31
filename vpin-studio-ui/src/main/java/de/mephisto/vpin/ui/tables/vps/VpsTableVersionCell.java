package de.mephisto.vpin.ui.tables.vps;


import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.connectors.vps.model.VpsTableVersion;
import de.mephisto.vpin.ui.vps.VpsUtil;
import javafx.beans.binding.Bindings;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.OverrunStyle;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.List;

/**
 * Cell of the VPS table version combo boxes (table data manager, tables sidebar).
 * The popup rows show version, authors, update date, features and comment like a VPS download entry,
 * wrapped to the width of the combo box, the button cell is a single line (version + authors + date) that fits into the 30px combo box.
 */
public class VpsTableVersionCell extends ListCell<VpsTableVersion> {

  /**
   * the popup is wider than a narrow combo box, e.g. the one of the tables sidebar
   */
  private static final double MIN_POPUP_WIDTH = 360;
  /**
   * added by the combo box to the width of the widest row, for the border and the vertical scroll bar of the popup list
   */
  private static final double POPUP_DECORATION_WIDTH = 30;

  /**
   * null for the button cell
   */
  private final ComboBox<?> popupOwner;

  /**
   * Button cell (single line)
   */
  public VpsTableVersionCell() {
    this.popupOwner = null;
  }

  /**
   * Popup cell (full entry)
   *
   * @param popupOwner the combo box, its width is the one of the popup rows
   */
  public VpsTableVersionCell(ComboBox<?> popupOwner) {
    this.popupOwner = popupOwner;
    getStyleClass().add("vps-version-cell");
  }

  @Override
  protected void updateItem(VpsTableVersion item, boolean empty) {
    super.updateItem(item, empty);
    setGraphic(null);
    setText(null);
    if (item != null && !empty) {
      setGraphic(popupOwner == null ? createCompact(item) : createEntry(item));
    }
  }

  /**
   * The list asks for the height without a width, the wrapped lines would not be counted.
   */
  @Override
  protected double computePrefHeight(double width) {
    Node graphic = getGraphic();
    if (popupOwner != null && graphic instanceof VBox entry) {
      return snappedTopInset() + snapSizeY(entry.prefHeight(entry.getPrefWidth())) + snappedBottomInset();
    }
    return super.computePrefHeight(width);
  }

  private HBox createCompact(VpsTableVersion item) {
    HBox row = new HBox(8);
    row.setAlignment(Pos.CENTER_LEFT);
    row.setMinWidth(0);

    row.getChildren().add(createVersionLabel(item));

    Label authors = createAuthorsLabel(item);
    if (authors != null) {
      row.getChildren().add(authors);
    }

    Label date = new Label(formatDate(item));
    date.getStyleClass().add("sm-small");
    date.setMinWidth(Label.USE_PREF_SIZE);
    row.getChildren().add(date);
    return row;
  }

  private VBox createEntry(VpsTableVersion item) {
    VBox entry = new VBox(4);
    entry.prefWidthProperty().bind(Bindings.createDoubleBinding(
        () -> Math.floor(Math.max(popupOwner.getWidth(), MIN_POPUP_WIDTH) - POPUP_DECORATION_WIDTH - getInsets().getLeft() - getInsets().getRight()),
        popupOwner.widthProperty(), insetsProperty()));
    entry.setMinWidth(Region.USE_PREF_SIZE);
    entry.setMaxWidth(Region.USE_PREF_SIZE);

    HBox line = new HBox(8);
    line.setAlignment(Pos.CENTER_LEFT);
    line.getChildren().add(createVersionLabel(item));
    Label authors = createAuthorsLabel(item);
    if (authors != null) {
      line.getChildren().add(authors);
    }
    entry.getChildren().add(line);

    FlowPane infoLine = new FlowPane(6, 4);
    infoLine.setAlignment(Pos.CENTER_LEFT);
    Label date = new Label(Messages.get("tables.section_vps.updated", formatDate(item)));
    date.getStyleClass().add("sm-small");
    date.setMinWidth(Label.USE_PREF_SIZE);
    infoLine.getChildren().add(date);

    List<String> features = item.getFeatures();
    if (features != null) {
      for (String feature : features) {
        Label badge = new Label(feature);
        badge.getStyleClass().addAll("sm-pill", "sm-pill-ok");
        badge.setMinWidth(Label.USE_PREF_SIZE);
        badge.setTooltip(new Tooltip(VpsUtil.getFeatureColorTooltip(feature)));
        infoLine.getChildren().add(badge);
      }
    }
    entry.getChildren().add(infoLine);

    String comment = item.getComment();
    if (!StringUtils.isBlank(comment)) {
      Label commentLabel = new Label(comment.trim());
      commentLabel.getStyleClass().add("sm-small");
      commentLabel.setWrapText(true);
      entry.getChildren().add(commentLabel);
    }
    return entry;
  }

  private static Label createVersionLabel(VpsTableVersion item) {
    String version = StringUtils.defaultIfBlank(item.getVersion(), "-");
    Label label = new Label(version);
    label.getStyleClass().add("vps-entry-version");
    label.setMinWidth(Label.USE_PREF_SIZE);
    return label;
  }

  private static Label createAuthorsLabel(VpsTableVersion item) {
    if (item.getAuthors() == null || item.getAuthors().isEmpty()) {
      return null;
    }
    String authors = String.join(", ", item.getAuthors());
    Label label = new Label(authors);
    label.getStyleClass().add("sm-text");
    label.setTextOverrun(OverrunStyle.ELLIPSIS);
    label.setMinWidth(0);
    label.setMaxWidth(Double.MAX_VALUE);
    label.setTooltip(new Tooltip(authors));
    HBox.setHgrow(label, Priority.ALWAYS);
    return label;
  }

  private static String formatDate(VpsTableVersion item) {
    if (item.getCreatedAt() == null || item.getCreatedAt() <= 0) {
      return Messages.get("tables.section_vps.unknown");
    }
    return DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(item.getCreatedAt()));
  }
}
