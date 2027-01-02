package de.mephisto.vpin.server.directb2s;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Finds the DMD area on the DMD image of a backglass, like the "Detect position" action of the B2S plugin of VPX 10.9
 * (vpinball {@code plugins/b2s/DMDOverlay/DMDOverlay.cpp} {@code Renderer::SearchDmdSubFrame}): the largest dark
 * rectangle, favoring wide and centered ones, searched with a luminance threshold that is refined in 7 passes, then
 * padded and fitted to the aspect ratio of the DMD.
 */
public class B2SDmdAreaDetector {

  /**
   * The aspect ratio of the standard 128x32 DMD. The plugin uses the size of the running DMD, which is not known here.
   */
  public static final float DEFAULT_ASPECT_RATIO = 4f;

  private static final int PASSES = 7;

  /**
   * An area with a visible edge on so many sides is most likely the cutout of the DMD and not just dark artwork.
   */
  static final int RELIABLE_SIDES = 3;

  /** the luminance outside of the area must be that much higher than inside */
  private static final float MIN_CONTRAST = 24f;
  /** the share of a side that must have this contrast */
  private static final float MIN_EDGE_SHARE = 0.8f;
  /** the share of a row or column that must be dark to belong to the area */
  private static final float MIN_DARK_SHARE = 0.9f;
  /** how much wider or higher than the DMD the dark rectangle may be */
  private static final float MAX_RATIO_DEVIATION = 2f;

  /**
   * @param area        the DMD area in image pixels (origin at the top left)
   * @param closedSides the number of sides with a visible edge, 0 to 4. 0 too if the dark rectangle does not have the
   *                    shape of a DMD
   */
  public record Detection(@NonNull Rectangle area, int closedSides) {
    public boolean isReliable() {
      return closedSides >= RELIABLE_SIDES;
    }
  }

  private B2SDmdAreaDetector() {
  }

  /**
   * @return the DMD area in image pixels (origin at the top left), null if none was found
   */
  @Nullable
  public static Rectangle detect(@NonNull BufferedImage image, float dmdAspectRatio) {
    Detection detection = detectArea(image, dmdAspectRatio);
    return detection != null ? detection.area() : null;
  }

  /**
   * @return the DMD area and how clearly it is bounded, null if none was found
   */
  @Nullable
  public static Detection detectArea(@NonNull BufferedImage image, float dmdAspectRatio) {
    int texW = image.getWidth();
    int texH = image.getHeight();
    if (texW <= 0 || texH <= 0) {
      return null;
    }
    int[] rgb = image.getRGB(0, 0, texW, texH, null, 0, texW);
    float[] lums = new float[rgb.length];
    for (int i = 0; i < rgb.length; i++) {
      int p = rgb[i];
      // the luma of the plugin (8 bit sRGB values, alpha ignored)
      lums[i] = 0.299f * ((p >> 16) & 0xFF) + 0.587f * ((p >> 8) & 0xFF) + 0.114f * (p & 0xFF);
    }

    int padding = (2 * texW) / 1920;
    float lumMin = 0f;
    float lumMax = 256f;
    int[] searchFrame = {0, 0, texW, texH};
    int[] bestFrame = new int[4];
    int[] bestDark = new int[4];
    for (int search = 0; search < PASSES; search++) {
      float lumLimit = (lumMin + lumMax) * 0.5f;

      // find the largest dark rectangle in the search area
      int[] subFrame = new int[4];
      int[] subDark = new int[4];
      int[] searchSubFrame = new int[4];
      Deque<Integer> st = new ArrayDeque<>();
      // height of the dark columns above each pixel of the row, as the rows are scanned downward
      int[] heights = new int[texW];
      int startX = searchFrame[0];
      int endX = searchFrame[0] + searchFrame[2];
      for (int y = searchFrame[1]; y < searchFrame[1] + searchFrame[3]; y++) {
        int row = y * texW;
        for (int x = startX; x < endX; x++) {
          if (lums[row + x] < lumLimit) {
            heights[x] += 1;
          }
          else {
            heights[x] = 0;
          }
        }

        // evaluate each rectangle that can be formed with the heights of the columns
        for (int x = startX; x <= endX; x++) {
          while (!st.isEmpty() && (x == endX || heights[st.peek()] > heights[x])) {
            int height = heights[st.pop()];
            int width = st.isEmpty() ? (x - startX) : (x - st.peek() - 1);
            if (width > 6 * padding && height > 3 * padding) {
              int[] unpadded = {st.isEmpty() ? startX : st.peek() + 1, y - height + 1, width, height};
              // extends the search area of the next pass to include this area, even if it is not selected
              if (searchSubFrame[2] == 0) {
                searchSubFrame = unpadded.clone();
              }
              else {
                int nx = Math.min(searchSubFrame[0], unpadded[0]);
                int ny = Math.min(searchSubFrame[1], unpadded[1]);
                int nw = Math.max(searchSubFrame[0] + searchSubFrame[2], unpadded[0] + unpadded[2]) - nx;
                int nh = Math.max(searchSubFrame[1] + searchSubFrame[3], unpadded[1] + unpadded[3]) - ny;
                searchSubFrame = new int[]{nx, ny, nw, nh};
              }
              // add some padding and fit to the aspect ratio of the DMD
              int[] frame = {unpadded[0] + padding, unpadded[1] + padding, unpadded[2] - 2 * padding, unpadded[3] - 2 * padding};
              float ar = (float) frame[2] / (float) frame[3];
              if (ar > dmdAspectRatio) {
                int w = (int) ((float) frame[3] * dmdAspectRatio);
                frame[0] += (frame[2] - w) / 2;
                frame[2] = w;
              }
              else {
                int h = (int) ((float) frame[2] / dmdAspectRatio);
                frame[1] += (frame[3] - h) / 2;
                frame[3] = h;
              }
              // the area must be large enough (at least 1/3 of the image width)
              if (3 * frame[2] >= texW && heuristic(frame, texW) > heuristic(subFrame, texW)) {
                subFrame = frame;
                subDark = unpadded;
              }
            }
          }
          if (x < endX) {
            st.push(x);
          }
        }
      }

      if (subFrame[3] > 0) {
        lumMax = lumLimit;
        bestFrame = subFrame;
        bestDark = subDark;
        searchFrame = searchSubFrame;
      }
      else {
        lumMin = lumLimit;
      }
    }

    if (bestFrame[2] <= 0 || bestFrame[3] <= 0) {
      return null;
    }
    Rectangle dark = new Rectangle(bestDark[0], bestDark[1], bestDark[2], bestDark[3]);
    return new Detection(new Rectangle(bestFrame[0], bestFrame[1], bestFrame[2], bestFrame[3]),
        countClosedSides(lums, texW, texH, dark, dmdAspectRatio));
  }

  /**
   * Extends the dark rectangle up to its real edges, the search stops at the lowest luminance with a large enough area,
   * and counts the sides with something brighter next to them. A side at the edge of the image is not closed.
   */
  private static int countClosedSides(float[] lums, int texW, int texH, @NonNull Rectangle dark, float dmdAspectRatio) {
    float limit = median(lums, texW, dark) + MIN_CONTRAST;
    int left = dark.x;
    int top = dark.y;
    int right = dark.x + dark.width;
    int bottom = dark.y + dark.height;
    boolean extended = true;
    while (extended) {
      extended = false;
      if (left > 0 && darkShare(lums, texW, left - 1, top, left, bottom, limit) >= MIN_DARK_SHARE) {
        left--;
        extended = true;
      }
      if (right < texW && darkShare(lums, texW, right, top, right + 1, bottom, limit) >= MIN_DARK_SHARE) {
        right++;
        extended = true;
      }
      if (top > 0 && darkShare(lums, texW, left, top - 1, right, top, limit) >= MIN_DARK_SHARE) {
        top--;
        extended = true;
      }
      if (bottom < texH && darkShare(lums, texW, left, bottom, right, bottom + 1, limit) >= MIN_DARK_SHARE) {
        bottom++;
        extended = true;
      }
    }

    float ratio = (float) (right - left) / (bottom - top);
    if (ratio > dmdAspectRatio * MAX_RATIO_DEVIATION || ratio < dmdAspectRatio / MAX_RATIO_DEVIATION) {
      return 0;
    }

    // edges are blurred and frames have rounded corners
    int band = Math.max(3, texW / 80);
    int sides = 0;
    sides += isClosed(lums, texW, texH, left, right, top - 1, -1, band, true, limit) ? 1 : 0;
    sides += isClosed(lums, texW, texH, left, right, bottom, 1, band, true, limit) ? 1 : 0;
    sides += isClosed(lums, texW, texH, top, bottom, left - 1, -1, band, false, limit) ? 1 : 0;
    sides += isClosed(lums, texW, texH, top, bottom, right, 1, band, false, limit) ? 1 : 0;
    return sides;
  }

  /**
   * @param from  the start of the side
   * @param to    the end of the side, exclusive
   * @param start the first row or column outside of the area
   * @param step  the direction away from the area
   */
  private static boolean isClosed(float[] lums, int texW, int texH, int from, int to, int start, int step, int band, boolean horizontal, float limit) {
    int max = horizontal ? texH : texW;
    int closed = 0;
    for (int i = from; i < to; i++) {
      for (int n = 0, p = start; n < band && p >= 0 && p < max; n++, p += step) {
        if (lums[horizontal ? p * texW + i : i * texW + p] >= limit) {
          closed++;
          break;
        }
      }
    }
    return closed >= MIN_EDGE_SHARE * (to - from);
  }

  private static float darkShare(float[] lums, int texW, int x1, int y1, int x2, int y2, float limit) {
    int dark = 0;
    for (int y = y1; y < y2; y++) {
      for (int x = x1; x < x2; x++) {
        if (lums[y * texW + x] < limit) {
          dark++;
        }
      }
    }
    return (float) dark / ((x2 - x1) * (y2 - y1));
  }

  private static float median(float[] lums, int texW, @NonNull Rectangle area) {
    int[] histogram = new int[256];
    for (int y = area.y; y < area.y + area.height; y++) {
      for (int x = area.x; x < area.x + area.width; x++) {
        histogram[Math.min(255, (int) lums[y * texW + x])]++;
      }
    }
    int count = 0;
    for (int i = 0; i < histogram.length; i++) {
      count += histogram[i];
      if (2 * count >= area.width * area.height) {
        return i;
      }
    }
    return 0;
  }

  /**
   * @return the largest area of the given aspect ratio centered on the image, used when no DMD area is found
   */
  @NonNull
  public static Rectangle centered(int width, int height, float dmdAspectRatio) {
    int w = width;
    int h = (int) (width / dmdAspectRatio);
    if (h > height) {
      h = height;
      w = (int) (height * dmdAspectRatio);
    }
    return new Rectangle((width - w) / 2, (height - h) / 2, w, h);
  }

  /**
   * Selects large rectangles, favoring centered ones
   */
  private static float heuristic(int[] frame, int texW) {
    return (float) frame[2] / texW - Math.abs(0.5f - (float) (frame[0] + frame[2] / 2) / texW);
  }
}
