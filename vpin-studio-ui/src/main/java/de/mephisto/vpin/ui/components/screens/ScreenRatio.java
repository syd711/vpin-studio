package de.mephisto.vpin.ui.components.screens;

/**
 * The aspect ratio of a screen, given by the size it had before it was resized. This size is kept as reference for all
 * following changes, otherwise the ratio drifts because the sizes are rounded to whole pixels.
 */
record ScreenRatio(int width, int height) {

  boolean isValid() {
    return width > 0 && height > 0;
  }

  int heightFor(int newWidth) {
    return (int) Math.round((double) newWidth * height / width);
  }

  int widthFor(int newHeight) {
    return (int) Math.round((double) newHeight * width / height);
  }

  /**
   * @return true if the size has this ratio, apart from the rounding
   */
  boolean matches(int otherWidth, int otherHeight) {
    return isValid() && (heightFor(otherWidth) == otherHeight || widthFor(otherHeight) == otherWidth);
  }

  /**
   * @return the width and height with this ratio: as wide as requested, but smaller if it exceeds the maximum size
   */
  int[] fit(int requestedWidth, int maxWidth, int maxHeight) {
    int newWidth = Math.min(requestedWidth, maxWidth);
    int newHeight = heightFor(newWidth);
    if (newHeight > maxHeight) {
      newHeight = maxHeight;
      newWidth = Math.min(widthFor(newHeight), maxWidth);
    }
    return new int[]{Math.max(1, newWidth), Math.max(1, newHeight)};
  }

  /**
   * Resizes a screen by dragging its bottom right corner, the corner stays on the diagonal of the screen.
   *
   * @param cornerX    the horizontal distance of the mouse to the left border of the screen
   * @param cornerY    the vertical distance of the mouse to the top border of the screen
   * @param snapWidth  the width at which the right border snaps
   * @param snapHeight the height at which the bottom border snaps
   * @param snap       the distance in which the borders snap
   * @param minSize    the minimum width and height, ignored if the maximum size is smaller
   * @return the new width and height
   */
  int[] resize(double cornerX, double cornerY, int snapWidth, int snapHeight, double snap, int minSize, int maxWidth, int maxHeight) {
    double factor = (cornerX * width + cornerY * height) / ((double) width * width + (double) height * height);
    if (Math.abs(factor * width - snapWidth) <= snap) {
      factor = (double) snapWidth / width;
    }
    else if (Math.abs(factor * height - snapHeight) <= snap) {
      factor = (double) snapHeight / height;
    }
    factor = Math.max(factor, Math.max((double) minSize / width, (double) minSize / height));
    factor = Math.min(factor, Math.min((double) maxWidth / width, (double) maxHeight / height));
    return new int[]{Math.max(1, (int) Math.round(factor * width)), Math.max(1, (int) Math.round(factor * height))};
  }
}
