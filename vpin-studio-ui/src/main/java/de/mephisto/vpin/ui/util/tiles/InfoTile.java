package de.mephisto.vpin.ui.util.tiles;

import javafx.beans.property.StringProperty;
import javafx.scene.control.Label;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import org.kordamp.ikonli.javafx.FontIcon;

/**
 * One fact / rule: round icon badge, bold title and a wrapped hint sentence.
 * Place several of them in an {@link InfoTileRow} so they get equal widths and a correct height.
 * <pre>
 * &lt;InfoTile icon="mdi2m-monitor" title="%key.title" text="%key.text" variant="ok"/&gt;
 * </pre>
 * Variants: {@code info} (default), {@code ok}, {@code warn}.
 */
public class InfoTile extends HBox {
  public static final String VARIANT_INFO = "info";
  public static final String VARIANT_OK = "ok";
  public static final String VARIANT_WARN = "warn";

  private final FontIcon fontIcon = new FontIcon();
  private final Label titleLabel = new Label();
  private final Label textLabel = new Label();
  private String variant = VARIANT_INFO;

  public InfoTile() {
    getStyleClass().add("sm-info-tile");
    setMaxWidth(Double.MAX_VALUE);

    fontIcon.setIconSize(16);
    StackPane badge = new StackPane(fontIcon);
    badge.getStyleClass().add("sm-info-tile-icon");

    titleLabel.getStyleClass().add("sm-text-bold");
    titleLabel.setWrapText(true);
    textLabel.getStyleClass().add("sm-hint");
    textLabel.setWrapText(true);
    textLabel.managedProperty().bind(textLabel.textProperty().isNotEmpty());
    textLabel.visibleProperty().bind(textLabel.managedProperty());

    VBox body = new VBox(2, titleLabel, textLabel);
    body.setMinWidth(0);
    HBox.setHgrow(body, Priority.ALWAYS);

    getChildren().setAll(badge, body);
    setVariant(VARIANT_INFO);
  }

  public String getIcon() {
    return fontIcon.getIconLiteral();
  }

  public void setIcon(String iconLiteral) {
    fontIcon.setIconLiteral(iconLiteral);
  }

  public StringProperty titleProperty() {
    return titleLabel.textProperty();
  }

  public String getTitle() {
    return titleLabel.getText();
  }

  public void setTitle(String title) {
    titleLabel.setText(title);
  }

  public StringProperty textProperty() {
    return textLabel.textProperty();
  }

  public String getText() {
    return textLabel.getText();
  }

  public void setText(String text) {
    textLabel.setText(text);
  }

  public String getVariant() {
    return variant;
  }

  public void setVariant(String variant) {
    String v = variant == null ? VARIANT_INFO : variant.trim().toLowerCase();
    if (!v.equals(VARIANT_OK) && !v.equals(VARIANT_WARN)) {
      v = VARIANT_INFO;
    }
    this.variant = v;
    getStyleClass().removeAll("sm-info-tile-ok", "sm-info-tile-warn");
    fontIcon.getStyleClass().removeAll("c-icon-info", "c-icon-ok", "c-icon-warn");
    if (!v.equals(VARIANT_INFO)) {
      getStyleClass().add("sm-info-tile-" + v);
    }
    fontIcon.getStyleClass().add("c-icon-" + v);
  }
}
