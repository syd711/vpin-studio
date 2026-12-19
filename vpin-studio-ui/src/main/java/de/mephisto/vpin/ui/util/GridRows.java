package de.mephisto.vpin.ui.util;

import javafx.scene.Node;
import javafx.scene.layout.GridPane;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Shows only some rows of a {@link GridPane}, e.g. the settings an emulator supports. Hidden rows are taken out of the
 * layout and the remaining rows are renumbered, as a GridPane keeps the gap of an empty row in the middle.
 * {@link #showAll(GridPane)} restores the original rows.
 */
public class GridRows {
  private static final String ROW_KEY = GridRows.class.getName() + ".row";
  private static final String HIDDEN_KEY = GridRows.class.getName() + ".hidden";

  /**
   * Shows only the rows that contain one of the given nodes.
   */
  public static void showOnly(GridPane grid, Collection<? extends Node> keep) {
    showAll(grid);
    List<Node> children = List.copyOf(grid.getChildren());
    Set<Integer> keptRows = keep.stream().filter(children::contains).map(GridRows::originalRow).collect(Collectors.toCollection(TreeSet::new));
    List<Integer> order = List.copyOf(keptRows);

    for (Node child : children) {
      int row = originalRow(child);
      if (keptRows.contains(row)) {
        GridPane.setRowIndex(child, order.indexOf(row));
      }
      else if (child.isVisible()) {
        // nodes hidden by their controller are left alone
        child.getProperties().put(HIDDEN_KEY, Boolean.TRUE);
        child.setVisible(false);
        child.setManaged(false);
      }
    }
  }

  /**
   * Restores the rows hidden by {@link #showOnly(GridPane, Collection)}.
   */
  public static void showAll(GridPane grid) {
    for (Node child : grid.getChildren()) {
      Object row = child.getProperties().get(ROW_KEY);
      if (row != null) {
        GridPane.setRowIndex(child, (Integer) row);
      }
      if (child.getProperties().remove(HIDDEN_KEY) != null) {
        child.setManaged(true);
        child.setVisible(true);
      }
    }
  }

  private static int originalRow(Node child) {
    Object row = child.getProperties().get(ROW_KEY);
    if (row == null) {
      Integer index = GridPane.getRowIndex(child);
      row = index != null ? index : 0;
      child.getProperties().put(ROW_KEY, row);
    }
    return (Integer) row;
  }
}
