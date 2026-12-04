package de.mephisto.vpin.ui.preferences;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import javafx.application.Platform;
import javafx.geometry.Bounds;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.ContentDisplay;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.input.KeyCode;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import org.apache.commons.lang3.StringUtils;
import org.kordamp.ikonli.javafx.FontIcon;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The navigation of the preferences and the VPin Mania settings (scene-preferences.fxml,
 * mania/scene-mania-preferences.fxml): collapsible sections with icon entries and an optional search field
 * that also searches the texts of the preference pages. Each entry is identified by the fxml file of its page.
 */
public class PreferencesNavigation {
  private final static Logger LOG = LoggerFactory.getLogger(PreferencesNavigation.class);

  private final static Pattern KEY_PATTERN = Pattern.compile("\"%([A-Za-z0-9_.\\-]+)\"");

  /**
   * the collapsed sections, kept while the application runs
   */
  private final static Set<String> collapsedSections = new HashSet<>();

  private final VBox container;
  private final ScrollPane scrollPane;
  private final Class<?> resourceBase;
  private final Consumer<String> onSelect;
  private final List<Section> sections = new ArrayList<>();
  private final Label noResultsLabel;

  private TextField searchField;
  private Item selection;
  private String query = "";

  public PreferencesNavigation(VBox container, ScrollPane scrollPane, Class<?> resourceBase, Consumer<String> onSelect) {
    this.container = container;
    this.scrollPane = scrollPane;
    this.resourceBase = resourceBase;
    this.onSelect = onSelect;

    noResultsLabel = new Label(Messages.get("preferences.nav.no_results"));
    noResultsLabel.getStyleClass().add("pref-nav-empty");
    noResultsLabel.setWrapText(true);
    noResultsLabel.managedProperty().bind(noResultsLabel.visibleProperty());
    noResultsLabel.setVisible(false);
    container.getChildren().add(noResultsLabel);
  }

  /**
   * Connects the search field and its clear button (optional).
   */
  public void setSearchField(TextField searchField, Button clearButton) {
    this.searchField = searchField;
    clearButton.visibleProperty().bind(searchField.textProperty().isNotEmpty());
    clearButton.setOnAction(e -> {
      searchField.clear();
      searchField.requestFocus();
    });
    searchField.textProperty().addListener((obs, o, n) -> {
      query = StringUtils.trimToEmpty(n).toLowerCase(Locale.ROOT);
      refresh();
    });
    searchField.setOnKeyPressed(e -> {
      if (e.getCode() == KeyCode.ESCAPE && !searchField.getText().isEmpty()) {
        searchField.clear();
        e.consume();
      }
      else if (e.getCode() == KeyCode.ENTER) {
        // open the first match
        sections.stream().flatMap(s -> s.items.stream()).filter(Item::isShown).findFirst().ifPresent(i -> select(i.screen, true));
        e.consume();
      }
    });
  }

  public void focusSearch() {
    if (searchField != null) {
      searchField.requestFocus();
      searchField.selectAll();
    }
  }

  public Section section(String caption) {
    Section section = new Section(caption);
    sections.add(section);
    container.getChildren().add(container.getChildren().size() - 1, section.root);
    return section;
  }

  /**
   * Marks the entry of the given page as selected, expanding its section and scrolling it into view.
   */
  public void select(String screen) {
    select(screen, false);
  }

  private void select(String screen, boolean notify) {
    Item item = find(screen);
    if (selection != null) {
      selection.button.getStyleClass().remove("pref-nav-item-selected");
    }
    selection = item;
    if (item != null) {
      item.button.getStyleClass().add("pref-nav-item-selected");
      if (item.section.isCollapsed()) {
        item.section.setCollapsed(false);
      }
      scrollIntoView(item.button);
      if (notify) {
        onSelect.accept(screen);
      }
    }
  }

  public Item find(String screen) {
    for (Section section : sections) {
      for (Item item : section.items) {
        if (item.screen.equals(screen)) {
          return item;
        }
      }
    }
    return null;
  }

  /**
   * The title of the section that contains the given page, as shown in the navigation, or null.
   */
  public String getSectionTitle(String screen) {
    Item item = find(screen);
    return item != null ? item.section.getTitle() : null;
  }

  private void refresh() {
    boolean searching = !query.isEmpty();
    boolean anyShown = false;
    for (Section section : sections) {
      boolean sectionShown = false;
      for (Item item : section.items) {
        boolean shown = item.enabled && (!searching || item.matches(query));
        item.button.setVisible(shown);
        sectionShown |= shown;
      }
      section.root.setVisible(sectionShown);
      section.updateBody(searching);
      anyShown |= sectionShown;
    }
    noResultsLabel.setVisible(!anyShown && searching);
  }

  private void scrollIntoView(Node node) {
    if (scrollPane == null) {
      return;
    }
    Platform.runLater(() -> {
      Node content = scrollPane.getContent();
      double contentHeight = content.getBoundsInLocal().getHeight();
      double viewportHeight = scrollPane.getViewportBounds().getHeight();
      if (contentHeight <= viewportHeight) {
        return;
      }
      Bounds bounds = content.sceneToLocal(node.localToScene(node.getBoundsInLocal()));
      double top = (contentHeight - viewportHeight) * scrollPane.getVvalue();
      if (bounds.getMinY() < top || bounds.getMaxY() > top + viewportHeight) {
        double target = bounds.getMinY() - (viewportHeight - bounds.getHeight()) / 2;
        scrollPane.setVvalue(Math.max(0, Math.min(1, target / (contentHeight - viewportHeight))));
      }
    });
  }

  /**
   * The texts of the page, read from the resource keys of its fxml file.
   */
  private String readPageTexts(String screen) {
    StringBuilder builder = new StringBuilder();
    try (InputStream in = resourceBase.getResourceAsStream(screen)) {
      if (in != null) {
        String fxml = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        ResourceBundle bundle = Messages.getBundle();
        Matcher matcher = KEY_PATTERN.matcher(fxml);
        while (matcher.find()) {
          String key = matcher.group(1);
          if (bundle.containsKey(key)) {
            builder.append(bundle.getString(key)).append('\n');
          }
        }
      }
    }
    catch (Exception e) {
      LOG.warn("Failed to read the search texts of {}: {}", screen, e.getMessage());
    }
    return builder.toString().toLowerCase(Locale.ROOT);
  }

  public class Section {
    private final String caption;
    private final VBox root = new VBox();
    private final VBox body = new VBox(2);
    private final FontIcon chevron = new FontIcon("mdi2c-chevron-down");
    private final List<Item> items = new ArrayList<>();

    private Section(String caption) {
      this.caption = caption;
      root.getStyleClass().add("pref-nav-section");
      root.managedProperty().bind(root.visibleProperty());
      body.managedProperty().bind(body.visibleProperty());

      Label label = new Label(getTitle());
      label.getStyleClass().add("pref-nav-section-label");
      Region spacer = new Region();
      HBox.setHgrow(spacer, Priority.ALWAYS);
      chevron.setIconSize(16);
      HBox graphic = new HBox(label, spacer, chevron);
      graphic.setFillHeight(true);

      Button header = new Button();
      header.getStyleClass().add("pref-nav-section-header");
      header.setGraphic(graphic);
      header.setContentDisplay(ContentDisplay.GRAPHIC_ONLY);
      header.setMaxWidth(Double.MAX_VALUE);
      header.setMnemonicParsing(false);
      header.setOnAction(e -> setCollapsed(!isCollapsed()));
      graphic.prefWidthProperty().bind(header.widthProperty().subtract(24));

      root.getChildren().addAll(header, body);
      updateBody(false);
    }

    public Item item(String screen, String text, String icon) {
      Item item = new Item(this, screen, text, icon);
      items.add(item);
      body.getChildren().add(item.button);
      return item;
    }

    private String getTitle() {
      return caption.toUpperCase(Messages.getLocale());
    }

    public boolean isCollapsed() {
      return collapsedSections.contains(caption);
    }

    public void setCollapsed(boolean collapsed) {
      if (collapsed) {
        collapsedSections.add(caption);
      }
      else {
        collapsedSections.remove(caption);
      }
      updateBody(!query.isEmpty());
    }

    private void updateBody(boolean searching) {
      boolean expanded = searching || !isCollapsed();
      body.setVisible(expanded);
      chevron.setIconLiteral(expanded ? "mdi2c-chevron-down" : "mdi2c-chevron-right");
    }
  }

  public class Item {
    private final Section section;
    private final String screen;
    private final String text;
    private final Button button;
    private boolean enabled = true;
    private String searchText;

    private Item(Section section, String screen, String text, String icon) {
      this.section = section;
      this.screen = screen;
      this.text = text;

      FontIcon fontIcon = new FontIcon(icon);
      fontIcon.setIconSize(18);
      button = new Button(text, fontIcon);
      button.getStyleClass().add("pref-nav-item");
      button.setMnemonicParsing(false);
      button.setMaxWidth(Double.MAX_VALUE);
      button.managedProperty().bind(button.visibleProperty());
      button.setOnAction(e -> select(screen, true));
    }

    /**
     * Shows or hides the entry, e.g. depending on a feature flag. A section without any entry is hidden.
     */
    public Item setEnabled(boolean enabled) {
      this.enabled = enabled;
      refresh();
      return this;
    }

    public Button getButton() {
      return button;
    }

    private boolean isShown() {
      return button.isVisible();
    }

    private boolean matches(String query) {
      if (searchText == null) {
        searchText = (text + "\n" + section.caption).toLowerCase(Locale.ROOT) + "\n" + readPageTexts(screen);
      }
      for (String token : query.split("\\s+")) {
        if (!searchText.contains(token)) {
          return false;
        }
      }
      return true;
    }
  }
}
