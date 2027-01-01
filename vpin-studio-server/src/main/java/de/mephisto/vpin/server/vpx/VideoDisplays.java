package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpmu.VpmuRomSet;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.server.games.Game;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Tables whose score display is a video screen for the plugins of VPX 10.9, not a 4:1 DMD: LCD tables, and the games
 * PinMAME draws as video ({@code CORE_VIDEO} layouts, reported as CRT by libpinmame).
 */
public final class VideoDisplays {
  private final static Logger LOG = LoggerFactory.getLogger(VideoDisplays.class);

  static final float LCD_ASPECT_RATIO = 16f / 9f;

  /**
   * @param panel a dot matrix panel PinMAME draws as video: the Nixie plugin has no layout for it, because its DMD
   *              layouts ignore video sources and none of its screen layouts has this aspect ratio
   */
  public record VideoDisplay(int width, int height, boolean panel) {
  }

  /** by the start of the ROM name, from the PinMAME sources (Dec 2026). The ones of VPMU are in LCD_BY_ROM. */
  private static final Map<String, VideoDisplay> BY_ROM = new LinkedHashMap<>();

  static {
    // Spooky Pinball (pinHeck) and Stern SPIKE 1
    BY_ROM.put("jetsons_", new VideoDisplay(128, 64, true));
    BY_ROM.put("dominos_", new VideoDisplay(128, 32, true));
    BY_ROM.put("rzspook_", new VideoDisplay(128, 32, true));
    BY_ROM.put("smancp_", new VideoDisplay(64, 32, true));
    // Pinball 2000
    BY_ROM.put("rfm_", new VideoDisplay(640, 480, false));
    BY_ROM.put("swep1_", new VideoDisplay(640, 480, false));
    // Mr. Game
    for (String rom : new String[]{"dakar", "motrshow", "motrshwa", "macattck", "wcup90"}) {
      BY_ROM.put(rom, new VideoDisplay(256, 248, false));
    }
    // Bally: Baby Pac-Man has a rotated monitor. Gottlieb: Caveman
    BY_ROM.put("babypac", new VideoDisplay(192, 256, false));
    BY_ROM.put("granny", new VideoDisplay(256, 192, false));
    BY_ROM.put("caveman", new VideoDisplay(256, 240, false));
  }

  /**
   * The LCDs of the games VPMU plays, by the start of the ROM name (VPMU 1.4.8). Games with segment displays or several screens
   * are missing, all SPIKE 2 games have the same one.
   */
  private static final Map<String, VideoDisplay> LCD_BY_ROM = new LinkedHashMap<>();
  private static final String SPIKE_2 = "Stern SPIKE 2";
  private static final VideoDisplay SPIKE_2_LCD = lcd(1360, 768);

  static {
    LCD_BY_ROM.put("jb60_", lcd(800, 480));
    // Chicago Gaming, Pedretti Gaming
    for (String rom : new String[]{"afmr_", "mmr_", "mbr_", "ccr_"}) {
      LCD_BY_ROM.put(rom, lcd(1280, 320));
    }
    LCD_BY_ROM.put("fh2_", lcd(1280, 390));
    LCD_BY_ROM.put("whirltc_", lcd(1280, 390));
    LCD_BY_ROM.put("totanr_", lcd(1920, 445));
    // Spooky Pinball, Barrels of Fun, HEXA Pinball
    for (String rom : new String[]{"evildead_", "scooby_", "halloween_", "ultraman_", "beetlejuice_", "tcm_", "looney_", "rickmorty_", "labyrinth_", "dune_",
        "spacehunt_", "t3m_"}) {
      LCD_BY_ROM.put(rom, lcd(1280, 720));
    }
    LCD_BY_ROM.put("acnc_", lcd(1368, 768));
    // American Pinball, Barrels of Fun, Pinball Brothers
    for (String rom : new String[]{"houdini_", "okto_", "hotwheels_", "lov_", "winchester_", "alien_"}) {
      LCD_BY_ROM.put(rom, lcd(1366, 768));
    }
    for (String rom : new String[]{"tank_", "bbq_", "predator_"}) {
      LCD_BY_ROM.put(rom, lcd(1920, 1080));
    }
    LCD_BY_ROM.put("alienh_", lcd(1280, 800));
    // Dutch Pinball
    LCD_BY_ROM.put("tbl_", lcd(1366, 512));
    LCD_BY_ROM.put("bop2_", lcd(1932, 588));
  }

  @NonNull
  private static VideoDisplay lcd(int width, int height) {
    return new VideoDisplay(width, height, false);
  }

  private VideoDisplays() {
  }

  /** @return null for tables without ROM and games with a DMD or segment displays */
  @Nullable
  public static VideoDisplay getRomDisplay(@NonNull Game game) {
    VideoDisplay display = getRomDisplay(game.getRom());
    return display != null ? display : getRomDisplay(game.getRomAlias());
  }

  @Nullable
  static VideoDisplay getRomDisplay(@Nullable String rom) {
    if (rom == null) {
      return null;
    }
    String name = rom.strip().toLowerCase(Locale.ROOT);
    return BY_ROM.entrySet().stream().filter(e -> name.startsWith(e.getKey())).map(Map.Entry::getValue).findFirst().orElse(null);
  }

  /** @return the LCD of a game the VPMU plugin plays, null for all others and if its size is not known */
  @Nullable
  public static VideoDisplay getVpmuDisplay(@NonNull Game game) {
    return getVpmuDisplay(game.getRom());
  }

  @Nullable
  static VideoDisplay getVpmuDisplay(@Nullable String rom) {
    VpmuRomSet set = VpmuRomSets.find(rom);
    if (set == null || !set.playedByVpmu()) {
      return null;
    }
    return LCD_BY_ROM.entrySet().stream().filter(e -> set.name().startsWith(e.getKey())).map(Map.Entry::getValue).findFirst()
        .orElse(SPIKE_2.equals(set.system()) ? SPIKE_2_LCD : null);
  }

  /**
   * @return true if the user marked the table, if VPMU plays its ROM and the machine has an LCD, or if its own layout file only contains video screens and the ROM is not
   * one of the older games with a video display
   */
  public static boolean isLcdTable(@NonNull Game game) {
    if (game.isLcdTable() || getVpmuDisplay(game) != null) {
      return true;
    }
    NixieLayoutFile.Summary summary = readTableLayout(game);
    return summary != null && summary.onlyScreens() && getRomDisplay(game) == null;
  }

  /**
   * @return true if the layout file (.nix) of the table has been made for its display: it contains a single ScoreView
   * layout or only video screens. The Studio copies all layouts of the plugin into the file if only the look is changed.
   */
  public static boolean hasOwnLayout(@NonNull Game game) {
    NixieLayoutFile.Summary summary = readTableLayout(game);
    return summary != null && summary.isOwnLayout();
  }

  /** @return true if the layout file (.nix) of the table has a layout for the ScoreView */
  public static boolean hasScoreViewLayout(@NonNull Game game) {
    NixieLayoutFile.Summary summary = readTableLayout(game);
    return summary != null && summary.scoreViews() > 0;
  }

  /** @return width / height of the score display, 4:1 (the usual DMD) if it is not known */
  public static float getAspectRatio(@Nullable Game game) {
    if (game != null) {
      VideoDisplay display = getVpmuDisplay(game) != null ? getVpmuDisplay(game) : getRomDisplay(game);
      if (display != null) {
        return (float) display.width() / display.height();
      }
      if (isLcdTable(game)) {
        NixieLayoutFile.Summary summary = readTableLayout(game);
        return summary != null && summary.onlyScreens() && summary.screenRatio() > 0 ? summary.screenRatio() : LCD_ASPECT_RATIO;
      }
    }
    return 4f;
  }

  /** the .nix file named after the table, or the one named after its folder */
  @Nullable
  public static File findLayoutFile(@NonNull Game game) {
    File gameFile = game.getGameFile();
    if (gameFile == null || gameFile.getParentFile() == null) {
      return null;
    }
    File folder = gameFile.getParentFile();
    File file = new File(folder, FilenameUtils.getBaseName(gameFile.getName()) + ".nix");
    if (file.isFile()) {
      return file;
    }
    File folderFile = new File(folder, folder.getName() + ".nix");
    return folderFile.isFile() ? folderFile : null;
  }

  private static NixieLayoutFile.@Nullable Summary readTableLayout(@NonNull Game game) {
    File file = findLayoutFile(game);
    if (file == null) {
      return null;
    }
    try {
      return NixieLayoutFile.summarize(new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8));
    }
    catch (Exception e) {
      LOG.warn("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
      return null;
    }
  }
}
