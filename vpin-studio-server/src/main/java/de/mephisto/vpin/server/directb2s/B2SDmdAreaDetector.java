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

  private B2SDmdAreaDetector() {
  }

  /**
   * @return the DMD area in image pixels (origin at the top left), null if none was found
   */
  @Nullable
  public static Rectangle detect(@NonNull BufferedImage image, float dmdAspectRatio) {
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
    for (int search = 0; search < PASSES; search++) {
      float lumLimit = (lumMin + lumMax) * 0.5f;

      // find the largest dark rectangle in the search area
      int[] subFrame = new int[4];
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
        searchFrame = searchSubFrame;
      }
      else {
        lumMin = lumLimit;
      }
    }

    if (bestFrame[2] <= 0 || bestFrame[3] <= 0) {
      return null;
    }
    return new Rectangle(bestFrame[0], bestFrame[1], bestFrame[2], bestFrame[3]);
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
