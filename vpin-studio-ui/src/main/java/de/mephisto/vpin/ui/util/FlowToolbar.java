package de.mephisto.vpin.ui.util;

import javafx.beans.property.DoubleProperty;
import javafx.beans.property.SimpleDoubleProperty;
import javafx.geometry.Insets;
import javafx.geometry.Orientation;
import javafx.scene.Node;
import javafx.scene.control.Separator;
import javafx.scene.layout.Pane;

import java.util.ArrayList;
import java.util.List;

/**
 * Wrapping toolbar: lays out its children left to right and breaks into a new row when they do not fit (instead of the
 * overflow menu of a ToolBar). Vertical separators that would end up at the start or the end of a row are left out
 * (collapsed to 0x0 and transparent; their visible / managed state stays with the controllers). Items are vertically
 * centered in their row, separators get the row height.
 * Used by the table sidebar collapsibles, see UI-STYLEGUIDE.md "Toolbars".
 */
public class FlowToolbar extends Pane {

  private final DoubleProperty hgap = new SimpleDoubleProperty(this, "hgap", 8);
  private final DoubleProperty vgap = new SimpleDoubleProperty(this, "vgap", 8);

  public FlowToolbar() {
    getStyleClass().add("sm-flow-toolbar");
    hgap.addListener((o, ov, nv) -> requestLayout());
    vgap.addListener((o, ov, nv) -> requestLayout());
  }

  public DoubleProperty hgapProperty() {
    return hgap;
  }

  public double getHgap() {
    return hgap.get();
  }

  public void setHgap(double value) {
    hgap.set(value);
  }

  public DoubleProperty vgapProperty() {
    return vgap;
  }

  public double getVgap() {
    return vgap.get();
  }

  public void setVgap(double value) {
    vgap.set(value);
  }

  @Override
  public Orientation getContentBias() {
    return Orientation.HORIZONTAL;
  }

  @Override
  protected double computeMinWidth(double height) {
    double max = 0;
    for (Node child : getManagedChildren()) {
      if (!isSeparator(child)) {
        max = Math.max(max, child.prefWidth(-1));
      }
    }
    Insets insets = getInsets();
    return insets.getLeft() + max + insets.getRight();
  }

  @Override
  protected double computePrefWidth(double height) {
    List<List<Node>> rows = computeRows(Double.MAX_VALUE);
    double width = rows.isEmpty() ? 0 : rowWidth(rows.get(0));
    Insets insets = getInsets();
    return insets.getLeft() + width + insets.getRight();
  }

  @Override
  protected double computeMinHeight(double width) {
    return computePrefHeight(width);
  }

  @Override
  protected double computePrefHeight(double width) {
    Insets insets = getInsets();
    double available = width < 0 ? Double.MAX_VALUE : width - insets.getLeft() - insets.getRight();
    List<List<Node>> rows = computeRows(available);
    double height = 0;
    for (List<Node> row : rows) {
      height += rowHeight(row);
    }
    height += Math.max(0, rows.size() - 1) * getVgap();
    return insets.getTop() + height + insets.getBottom();
  }

  @Override
  protected void layoutChildren() {
    Insets insets = getInsets();
    double available = getWidth() - insets.getLeft() - insets.getRight();
    List<List<Node>> rows = computeRows(available);

    List<Node> placed = new ArrayList<>();
    double y = insets.getTop();
    for (List<Node> row : rows) {
      double height = rowHeight(row);
      double x = insets.getLeft();
      for (Node child : row) {
        double w = child.prefWidth(-1);
        double h = isSeparator(child) ? height : Math.min(height, child.prefHeight(w));
        child.resizeRelocate(snapPositionX(x), snapPositionY(y + (height - h) / 2), snapSizeX(w), snapSizeY(h));
        child.setOpacity(1);
        placed.add(child);
        x += w + getHgap();
      }
      y += height + getVgap();
    }

    for (Node child : getManagedChildren()) {
      if (!placed.contains(child)) {
        child.resizeRelocate(insets.getLeft(), insets.getTop(), 0, 0);
        child.setOpacity(0);
      }
    }
  }

  /**
   * Breaks the managed children into rows for the given content width; separators at the start or end of a row are
   * not part of any row.
   */
  private List<List<Node>> computeRows(double available) {
    List<List<Node>> rows = new ArrayList<>();
    List<Node> row = new ArrayList<>();
    double x = 0;
    for (Node child : getManagedChildren()) {
      double w = child.prefWidth(-1);
      boolean separator = isSeparator(child);
      if (!row.isEmpty() && x + getHgap() + w > available) {
        trimTrailingSeparators(row);
        rows.add(row);
        row = new ArrayList<>();
        x = 0;
      }
      if (row.isEmpty()) {
        if (separator) {
          continue;
        }
        x = w;
      }
      else {
        x += getHgap() + w;
      }
      row.add(child);
    }
    trimTrailingSeparators(row);
    if (!row.isEmpty()) {
      rows.add(row);
    }
    return rows;
  }

  private static void trimTrailingSeparators(List<Node> row) {
    while (!row.isEmpty() && isSeparator(row.get(row.size() - 1))) {
      row.remove(row.size() - 1);
    }
  }

  private double rowWidth(List<Node> row) {
    double width = 0;
    for (Node child : row) {
      width += child.prefWidth(-1);
    }
    return width + Math.max(0, row.size() - 1) * getHgap();
  }

  private static double rowHeight(List<Node> row) {
    double height = 0;
    for (Node child : row) {
      if (!isSeparator(child)) {
        height = Math.max(height, child.prefHeight(child.prefWidth(-1)));
      }
    }
    return height;
  }

  private static boolean isSeparator(Node node) {
    return node instanceof Separator separator && separator.getOrientation() == Orientation.VERTICAL;
  }
}
