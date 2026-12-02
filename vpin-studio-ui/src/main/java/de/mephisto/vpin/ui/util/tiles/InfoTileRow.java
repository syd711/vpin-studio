package de.mephisto.vpin.ui.util.tiles;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.IntegerProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.beans.property.SimpleIntegerProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.layout.Pane;

import java.util.List;

/**
 * Equal-width {@link InfoTile}s, all in one row by default or wrapped into {@code columns} per row
 * ({@code columns="1"} stacks them in narrow dialogs). The tiles of a row share the height the tallest one needs at the
 * width it really gets. A plain HBox computes that height from the children's preferred widths, which makes rows of
 * wrapping tiles far too tall.
 */
public class InfoTileRow extends Pane {
  private static final double MIN_TILE_WIDTH = 160;
  private static final double MAX_PREF_TILE_WIDTH = 360;

  private final DoubleProperty spacing = new SimpleDoubleProperty(this, "spacing", 14) {
    @Override
    protected void invalidated() {
      requestLayout();
    }
  };

  /** tiles per row, 0 = all tiles in one row */
  private final IntegerProperty columns = new SimpleIntegerProperty(this, "columns", 0) {
    @Override
    protected void invalidated() {
      requestLayout();
    }
  };

  public InfoTileRow() {
  }

  public DoubleProperty spacingProperty() {
    return spacing;
  }

  public double getSpacing() {
    return spacing.get();
  }

  public void setSpacing(double value) {
    spacing.set(value);
  }

  public IntegerProperty columnsProperty() {
    return columns;
  }

  public int getColumns() {
    return columns.get();
  }

  public void setColumns(int value) {
    columns.set(value);
  }

  @Override
  public Orientation getContentBias() {
    return Orientation.HORIZONTAL;
  }

  private int columnCount(int tiles) {
    int c = getColumns();
    return c <= 0 ? tiles : Math.min(c, tiles);
  }

  private double gaps(int count) {
    return count > 1 ? snapSpaceX(getSpacing()) * (count - 1) : 0;
  }

  @Override
  protected double computeMinWidth(double height) {
    int cols = columnCount(getManagedChildren().size());
    Insets in = getInsets();
    return in.getLeft() + in.getRight() + cols * MIN_TILE_WIDTH + gaps(cols);
  }

  @Override
  protected double computePrefWidth(double height) {
    List<Node> managed = getManagedChildren();
    int cols = columnCount(managed.size());
    double widest = 0;
    for (Node child : managed) {
      widest = Math.max(widest, Math.max(MIN_TILE_WIDTH, Math.min(MAX_PREF_TILE_WIDTH, child.prefWidth(-1))));
    }
    Insets in = getInsets();
    return in.getLeft() + in.getRight() + cols * widest + gaps(cols);
  }

  @Override
  protected double computeMinHeight(double width) {
    return computePrefHeight(width);
  }

  @Override
  protected double computePrefHeight(double width) {
    List<Node> managed = getManagedChildren();
    Insets in = getInsets();
    int cols = columnCount(managed.size());
    double tileWidth = tileWidth(width, cols);
    double total = 0;
    for (int start = 0; start < managed.size(); start += cols) {
      total += rowHeight(managed, start, cols, tileWidth);
    }
    int rows = cols == 0 ? 0 : (managed.size() + cols - 1) / cols;
    double vgaps = rows > 1 ? snapSpaceY(getSpacing()) * (rows - 1) : 0;
    return in.getTop() + in.getBottom() + total + vgaps;
  }

  private double rowHeight(List<Node> managed, int start, int cols, double tileWidth) {
    double max = 0;
    for (int i = start; i < Math.min(start + cols, managed.size()); i++) {
      max = Math.max(max, managed.get(i).prefHeight(tileWidth));
    }
    return snapSizeY(max);
  }

  private double tileWidth(double width, int cols) {
    if (cols == 0) {
      return 0;
    }
    double w = width;
    if (w < 0) {
      // no width given (e.g. a BorderPane sizing its center): use the current one once laid out
      w = getWidth() > 0 ? getWidth() : prefWidth(-1);
    }
    Insets in = getInsets();
    double inner = w - in.getLeft() - in.getRight() - gaps(cols);
    return Math.max(0, Math.floor(inner / cols));
  }

  @Override
  protected void layoutChildren() {
    List<Node> managed = getManagedChildren();
    if (managed.isEmpty()) {
      return;
    }
    Insets in = getInsets();
    int cols = columnCount(managed.size());
    double tileWidth = tileWidth(getWidth(), cols);
    double gap = snapSpaceX(getSpacing());
    double right = getWidth() - in.getRight();
    double y = in.getTop();
    for (int start = 0; start < managed.size(); start += cols) {
      double height = rowHeight(managed, start, cols, tileWidth);
      double x = in.getLeft();
      for (int i = start; i < Math.min(start + cols, managed.size()); i++) {
        // the last column takes the rounding remainder
        double w = (i - start) == cols - 1 ? right - x : tileWidth;
        managed.get(i).resizeRelocate(snapPositionX(x), snapPositionY(y), snapSizeX(w), height);
        x += tileWidth + gap;
      }
      y += height + snapSpaceY(getSpacing());
    }
  }
}
