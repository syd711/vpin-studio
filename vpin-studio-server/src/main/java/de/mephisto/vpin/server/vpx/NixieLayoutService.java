package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieRomDisplays;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.server.achievements.scoreserver.VpxIni;
import de.mephisto.vpin.server.emulators.EmulatorVersion;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * The score displays of the Nixie plugin of VPX 10.9. The plugin uses the first of these with a layout for the window:
 * {@code <table>.nix}, {@code <folder>.nix} next to the table, the {@code LayoutFolder} of the VPinballX.ini and the
 * layouts of the plugin. A custom source hides the following ones, so it always gets all their layouts.
 */
@Service
public class NixieLayoutService {
  private final static Logger LOG = LoggerFactory.getLogger(NixieLayoutService.class);

  static final String SECTION = "Plugin.Nixie";
  private static final List<String> RENDERERS = List.of(NixieSettings.RENDERER_B2S, NixieSettings.RENDERER_NIXIE, NixieSettings.RENDERER_PUP);
  static final String LAYOUT_FOLDER = "LayoutFolder";
  /** next to the VPinballX.ini, so that it survives updates of VPX */
  static final String STUDIO_FOLDER = "NixieLayouts";

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @NonNull
  public NixieSettings getSettings(@NonNull GameEmulator emulator, @Nullable Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    NixieSettings settings = new NixieSettings();
    settings.setPluginEnabled(vpxSettingsService.isPluginEnabled(emulator, "Nixie"));
    DisplayCheck scoreView = checkScoreView(emulator, values);
    settings.setScoreViewEnabled(scoreView.isEnabled());
    settings.setPupPluginEnabled(VpxPluginFolders.isPluginEnabled(VpxSettingsService.mergeTableIniValues(values, game), "PUP", emulator.getEmulatorVersion()));
    settings.setPupFirst(scoreView.isPupFirst());

    File folder = getLayoutFolder(emulator, values);
    File customFolder = getCustomFolder(emulator, values);
    settings.setLayoutsAvailable(folder != null);
    if (folder != null) {
      settings.setGlassImages(getGlassImages(folder));
    }

    NixieLayout global = new NixieLayout();
    global.setCustom(folder != null && folder.equals(customFolder));
    global.setPath(global.isCustom() ? folder.getAbsolutePath() : null);
    global.setRenderer(scoreView.hasB2SBeforeNixie() ? NixieSettings.RENDERER_B2S : NixieSettings.RENDERER_NIXIE);
    if (folder != null) {
      readFolder(folder, global);
    }
    settings.setGlobal(global);

    if (game != null) {
      NixieLayout table = new NixieLayout();
      File file = VideoDisplays.findLayoutFile(game);
      // the video screen of LCD tables is not created by PinMAME
      NixieRomDisplays romDisplays = getRomDisplays(game);
      settings.setRomDisplays(romDisplays);
      if (file != null) {
        table.setCustom(true);
        table.setPath(file.getAbsolutePath());
        NixieLayoutFile.Values layoutValues = new NixieLayoutFile.Values();
        NixieLayoutFile.read(read(file), layoutValues);
        layoutValues.writeTo(table);
        settings.setTableLayout(getEditableLayout(read(file), romDisplays));
        settings.setTableLayoutMismatch(romDisplays != null && !NixieLayoutFile.matches(read(file), romDisplays));
        settings.setTableLayoutCustom(settings.getTableLayout() != null);
        settings.setTableLayoutEditable(settings.getTableLayout() != null);
      }
      else if (folder != null) {
        readFolder(folder, table);
      }
      settings.setLcdTable(VideoDisplays.isLcdTable(game));
      settings.setOwnLayout(VideoDisplays.hasOwnLayout(game));
      if (file == null) {
        settings.setTableLayoutEditable(true);
      }
      if (settings.isTableLayoutEditable()) {
        if (settings.getTableLayout() != null) {
          settings.getTableLayouts().add(settings.getTableLayout());
        }
        settings.getTableLayouts().addAll(getSuggestedLayouts(game, romDisplays, folder));
        settings.setTableLayout(settings.getTableLayouts().getFirst());
      }
      table.setRenderer(getTableRenderer(emulator, game, values));
      settings.setTable(table);
    }
    return settings;
  }

  /**
   * Saves the look of the displays and the renderer for the table, or for all tables of the emulator without a table.
   */
  public void save(@NonNull GameEmulator emulator, @Nullable Game game, @NonNull NixieLayout layout) throws IOException {
    checkSupported(emulator);
    validate(layout);
    if (game == null && NixieSettings.RENDERER_PUP.equals(layout.getRenderer())) {
      throw new IllegalArgumentException("PUP can only be selected for a table.");
    }
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    File folder = getLayoutFolder(emulator, values);
    if (folder == null) {
      throw new IllegalStateException("The layouts of the Nixie plugin have not been found in \"" + emulator.getInstallationFolder() + "\".");
    }
    if (layout.getGlassImage() != null && !getGlassImages(folder).contains(layout.getGlassImage())) {
      throw new IllegalArgumentException("Unknown glass image \"" + layout.getGlassImage() + "\".");
    }
    NixieSettings current = getSettings(emulator, game);
    NixieLayout before = game != null ? current.getTable() : current.getGlobal();
    if (isLookChanged(before, layout)) {
      if (game != null) {
        saveTableLayout(game, folder, layout);
      }
      else {
        saveGlobalLayouts(emulator, values, folder, layout);
      }
    }
    if (game != null) {
      saveTableRenderer(emulator, game, values, layout.getRenderer(), before.getRenderer(), false);
    }
    else if (layout.getRenderer() != null && !layout.getRenderer().equals(before.getRenderer())) {
      File ini = requireWritableIni(emulator);
      VpxIni.setValues(ini, DisplayWindow.ScoreView.name(), getPriorities(emulator, VpxIni.readValues(ini), layout.getRenderer(), true));
      LOG.info("{} draws the ScoreView of tables without a PUP pack in {}", layout.getRenderer(), ini.getAbsolutePath());
    }
  }

  /**
   * Back to the inherited look and renderer: deletes the .nix file named after the table and its ScoreView priorities.
   * Without a table the LayoutFolder of the emulator is unset, the folder is only deleted if the Studio created it.
   */
  public void reset(@NonNull GameEmulator emulator, @Nullable Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (game != null) {
      File file = getTableLayoutFile(game);
      if (file.isFile()) {
        Files.delete(file.toPath());
        LOG.info("Deleted {}", file.getAbsolutePath());
        deletePictures(game, null);
      }
      saveTableRenderer(emulator, game, values, null, getTableRenderer(emulator, game, values), false);
      return;
    }
    File custom = getCustomFolder(emulator, values);
    if (custom != null) {
      File ini = requireWritableIni(emulator);
      VpxIni.setValues(ini, SECTION, Map.of(LAYOUT_FOLDER, ""));
      LOG.info("Reset the {} of {}", LAYOUT_FOLDER, ini.getAbsolutePath());
      if (custom.equals(getStudioFolder(ini))) {
        FileUtils.deleteDirectory(custom);
      }
    }
  }

  //------------------------------------------- layout for the display of the table -----------------------------------

  @Nullable
  static NixieRomDisplays getRomDisplays(@NonNull Game game) {
    return game.isLcdTable() ? null : PinmameDisplays.getDisplays(game);
  }

  /** @return the values of the layout to edit, null if the file can't be edited, see {@link NixieLayoutFile#selectLayout} */
  @Nullable
  private static NixieTableLayout getEditableLayout(@NonNull String text, @Nullable NixieRomDisplays displays) {
    String selected = NixieLayoutFile.selectLayout(text, displays);
    NixieTableLayout layout = selected != null ? NixieLayoutFile.readTableLayout(selected) : null;
    if (layout != null && !selected.equals(text) && layout.getBackgroundImage() == null && layout.fillsLayout()) {
      // the layouts of the plugin are too small to edit them with whole numbers, e.g. 128x32
      return NixieLayoutFile.toSuggestion(NixieLayoutFile.readLayout(selected).displays());
    }
    return layout;
  }

  /**
   * The plugin only uses a video layout with exactly the aspect ratio of the screen, the 16:9 one of VPX does not match most machines
   * with an LCD.
   *
   * @return the screen of the machine if the Nixie plugin draws the ScoreView of the table, but has no layout for it. Null if
   * it has one, or if the size of the screen is not known.
   */
  public VideoDisplays.@Nullable VideoDisplay getDisplayWithoutLayout(@NonNull GameEmulator emulator, @NonNull Game game) {
    VideoDisplays.VideoDisplay display = VideoDisplays.getVpmuDisplay(game);
    if (display == null || VideoDisplays.hasScoreViewLayout(game)) {
      return null;
    }
    Map<String, Map<String, String>> values = vpxSettingsService.getCachedIniValues(emulator);
    DisplayCheck scoreView = VpxSettingsCheckService.checkScoreView(values, emulator, game);
    if (!scoreView.isEnabled() || (scoreView.hasB2SBeforeNixie() && game.getDirectB2SFile() != null && game.getDirectB2SFile().isFile())) {
      return null;
    }
    File folder = getLayoutFolder(emulator, values);
    for (File file : folder != null ? listLayouts(folder) : List.<File>of()) {
      try {
        List<NixieLayoutFile.Display> template = readTemplate(folder, file);
        NixieTableLayout layout = template != null ? NixieLayoutFile.toSuggestion(template) : null;
        if (layout != null && isSameDisplay(layout, getSuggestedLayout(game))) {
          return null;
        }
      }
      catch (IOException e) {
        LOG.warn("Failed to read {}: {}", file.getAbsolutePath(), e.getMessage());
        return null;
      }
    }
    return display;
  }

  /** @return the best layout for the table, followed by all other ones */
  @NonNull
  private static List<NixieTableLayout> getSuggestedLayouts(@NonNull Game game, @Nullable NixieRomDisplays displays, @Nullable File folder) throws IOException {
    List<NixieTableLayout> result = new ArrayList<>();
    if (folder != null) {
      for (File file : listLayouts(folder)) {
        List<NixieLayoutFile.Display> template = readTemplate(folder, file);
        NixieTableLayout layout = template != null ? NixieLayoutFile.toSuggestion(template) : null;
        if (layout != null) {
          layout.setTemplate(file.getName());
          result.add(layout);
        }
      }
    }
    if (displays == null) {
      NixieTableLayout suggested = getSuggestedLayout(game);
      Optional<NixieTableLayout> same = result.stream().filter(l -> isSameDisplay(l, suggested)).findFirst();
      same.ifPresent(result::remove);
      result.addFirst(same.orElse(suggested));
      return result;
    }
    // the plugin prefers the layout with the most displays too
    Optional<NixieTableLayout> best = result.stream().filter(displays::matches)
        .max(Comparator.comparingInt(NixieLayoutFile::getScore));
    if (displays.getWidth() == 0 && (best.isEmpty() || best.get().getSegmentDisplays().size() < displays.getSegments().size())) {
      NixieTableLayout all = NixieLayoutFile.toSuggestion(NixieLayoutFile.createSegments(PinmameDisplays.getSegments(game)));
      if (all != null) {
        all.setTemplate(NixieTableLayout.TEMPLATE_ROM);
        result.addFirst(all);
      }
    }
    else if (best.isEmpty()) {
      result.addFirst(displays.isScreen() && !displays.isDmd() ? getSuggestedLayout(game)
          : NixieTableLayout.of(displays.getWidth(), displays.getHeight(), NixieSettings.DMD_STYLES.getFirst()));
    }
    best.ifPresent(layout -> {
      result.remove(layout);
      result.addFirst(layout);
    });
    return result;
  }

  private static boolean isSameDisplay(@NonNull NixieTableLayout layout, @NonNull NixieTableLayout other) {
    return !layout.hasSegments() && layout.getStyle().equals(other.getStyle())
        && layout.getSourceWidth() * other.getSourceHeight() == layout.getSourceHeight() * other.getSourceWidth();
  }

  /** @return the displays of a layout of the plugin with absolute image paths, null if it is not a simple one */
  private static @Nullable List<NixieLayoutFile.Display> readTemplate(@NonNull File folder, @NonNull File file) throws IOException {
    NixieLayoutFile.Layout layout = NixieLayoutFile.readLayout(NixieLayoutFile.join(List.of(read(file)), image -> toLayoutPath(folder, image)));
    return layout != null ? layout.displays() : null;
  }

  /** @return the displays the new layout is based on, null for a plain DMD or video screen */
  private @Nullable List<NixieLayoutFile.Display> getTemplate(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull NixieTableLayout layout,
                                                              NixieLayoutFile.@Nullable Layout former) throws IOException {
    List<NixieLayoutFile.Display> result = null;
    if (NixieTableLayout.TEMPLATE_ROM.equals(layout.getTemplate())) {
      result = NixieLayoutFile.createSegments(PinmameDisplays.getSegments(game));
    }
    else if (layout.getTemplate() != null) {
      File folder = getLayoutFolder(emulator, vpxSettingsService.getIniValues(emulator));
      // only the listed files, the name is not used as path
      for (File file : folder != null ? listLayouts(folder) : List.<File>of()) {
        if (file.getName().equals(layout.getTemplate())) {
          result = readTemplate(folder, file);
        }
      }
    }
    else if (former != null) {
      result = former.displays();
    }
    NixieTableLayout source = result != null && !result.isEmpty() ? NixieLayoutFile.toSuggestion(result) : null;
    if (source == null && (layout.getTemplate() != null || layout.hasSegments())) {
      throw new IllegalArgumentException("The display layout \"" + layout.getTemplate() + "\" does not exist.");
    }
    if (source != null && source.hasSegments() != layout.hasSegments()) {
      throw new IllegalArgumentException("The display does not match the display layout.");
    }
    return source != null ? result : null;
  }

  @NonNull
  private static NixieTableLayout getSuggestedLayout(@NonNull Game game) {
    VideoDisplays.VideoDisplay lcd = VideoDisplays.getVpmuDisplay(game);
    if (lcd != null) {
      return NixieTableLayout.of(lcd.width(), lcd.height(), NixieTableLayout.STYLE_LCD);
    }
    VideoDisplays.VideoDisplay display = VideoDisplays.getRomDisplay(game);
    if (display == null) {
      return NixieTableLayout.of(1920, 1080, NixieTableLayout.STYLE_LCD);
    }
    // the panels are video sources for Nixie too, so the styles of DMDs can't be used
    return NixieTableLayout.of(display.width(), display.height(), display.panel() ? NixieTableLayout.STYLE_LCD : NixieTableLayout.STYLE_CRT);
  }

  /**
   * Writes the layout file (.nix) of the table with its DMD, video screen or segment displays.
   *
   * @throws IllegalStateException if the existing file has anything else that would be lost, it is not replaced then
   */
  public void saveTableLayout(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull NixieTableLayout layout) throws IOException {
    checkSupported(emulator);
    validate(layout);
    File source = VideoDisplays.findLayoutFile(game);
    String former = source != null ? read(source) : null;
    String selected = former != null ? NixieLayoutFile.selectLayout(former, getRomDisplays(game)) : null;
    NixieTableLayout current = selected != null ? NixieLayoutFile.readTableLayout(selected) : null;
    if (former != null && current == null) {
      throw new IllegalStateException("\"" + source.getName() + "\" has several layouts or different displays and is not replaced.");
    }
    List<NixieLayoutFile.Display> template = getTemplate(emulator, game, layout, selected != null ? NixieLayoutFile.readLayout(selected) : null);
    File file = getTableLayoutFile(game);
    File picture = null;
    if (layout.getBackgroundImageData() != null) {
      String suffix = FilenameUtils.getExtension(layout.getBackgroundImage()).toLowerCase(Locale.ROOT);
      if (!NixiePictures.SUFFIXES.contains(suffix)) {
        throw new IllegalArgumentException("Unsupported background image \"" + layout.getBackgroundImage() + "\".");
      }
      byte[] data = Base64.getDecoder().decode(layout.getBackgroundImageData());
      picture = new File(file.getParentFile(), file.getName() + "." + suffix);
      Files.write(picture.toPath(), data);
      layout.setBackgroundImage("./" + picture.getName());
      layout.setBackgroundImageData(null);
    }
    else if (layout.getBackgroundImage() != null) {
      // no other files than the current one
      if (current == null || !layout.getBackgroundImage().equals(current.getBackgroundImage())) {
        throw new IllegalArgumentException("The background image \"" + layout.getBackgroundImage() + "\" has not been uploaded.");
      }
      picture = new File(file.getParentFile(), NixieLayoutFile.fileName(layout.getBackgroundImage()));
    }
    write(file, NixieLayoutFile.writeTableLayout(layout, former, template));
    deletePictures(game, picture);
    LOG.info("Saved the display layout of \"{}\" to {}", game.getGameDisplayName(), file.getAbsolutePath());
  }

  /**
   * @return the background image of the layout file with a single display, null if there is none
   */
  @Nullable
  public File getBackgroundImage(@NonNull Game game) throws IOException {
    File file = VideoDisplays.findLayoutFile(game);
    NixieTableLayout layout = file != null ? getEditableLayout(read(file), getRomDisplays(game)) : null;
    if (layout == null || layout.getBackgroundImage() == null
        || !NixiePictures.SUFFIXES.contains(FilenameUtils.getExtension(layout.getBackgroundImage()).toLowerCase(Locale.ROOT))) {
      return null;
    }
    // relative to the layout file or absolute
    File image = file.getParentFile().toPath().resolve(layout.getBackgroundImage()).normalize().toFile();
    return image.isFile() ? image : null;
  }

  private static void deletePictures(@NonNull Game game, @Nullable File used) throws IOException {
    for (File picture : NixiePictures.find(game.getGameFile())) {
      if (used == null || !picture.getName().equalsIgnoreCase(used.getName())) {
        Files.delete(picture.toPath());
      }
    }
  }

  private static void validate(@NonNull NixieTableLayout layout) {
    for (int size : new int[]{layout.getSourceWidth(), layout.getSourceHeight(), layout.getWidth(), layout.getHeight(), layout.getDisplayWidth(), layout.getDisplayHeight()}) {
      if (size < 1 || size > NixieTableLayout.MAX_SIZE) {
        throw new IllegalArgumentException("Invalid size " + size + ".");
      }
    }
    if (layout.getDisplayX() < 0 || layout.getDisplayY() < 0 || layout.getDisplayX() + layout.getDisplayWidth() > layout.getWidth()
        || layout.getDisplayY() + layout.getDisplayHeight() > layout.getHeight()) {
      throw new IllegalArgumentException("The display is outside of the layout.");
    }
    if (layout.hasSegments() ? layout.getStyle() != null && !NixieSettings.SEGMENT_STYLES.contains(layout.getStyle())
        : !NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) && !NixieSettings.DMD_STYLES.contains(layout.getStyle())) {
      throw new IllegalArgumentException("Unknown display style \"" + layout.getStyle() + "\".");
    }
  }

  //------------------------------------------- layouts ---------------------------------------------------------------

  private void saveTableLayout(@NonNull Game game, @NonNull File folder, @NonNull NixieLayout layout) throws IOException {
    File file = getTableLayoutFile(game);
    File source = VideoDisplays.findLayoutFile(game);
    String text;
    if (source != null) {
      text = read(source);
    }
    else {
      List<String> texts = new ArrayList<>();
      for (File f : listLayouts(folder)) {
        texts.add(read(f));
      }
      text = NixieLayoutFile.join(texts, image -> toLayoutPath(folder, image));
    }
    String glassPath = layout.getGlassImage() != null ? toLayoutPath(new File(folder, layout.getGlassImage())) : null;
    write(file, NixieLayoutFile.apply(text, layout, glassPath));
    LOG.info("Saved the Nixie layouts of \"{}\" to {}", game.getGameDisplayName(), file.getAbsolutePath());
  }

  private void saveGlobalLayouts(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values, @NonNull File folder,
                                 @NonNull NixieLayout layout) throws IOException {
    File target = folder;
    File ini = null;
    if (!folder.equals(getCustomFolder(emulator, values))) {
      ini = requireWritableIni(emulator);
      target = getStudioFolder(ini);
      FileUtils.copyDirectory(folder, target);
    }
    for (File file : listLayouts(target)) {
      write(file, NixieLayoutFile.apply(read(file), layout, layout.getGlassImage() != null ? "./" + layout.getGlassImage() : null));
    }
    if (ini != null) {
      VpxIni.setValues(ini, SECTION, Map.of(LAYOUT_FOLDER, vpxSettingsService.toFolderValue(emulator, ini, SECTION, LAYOUT_FOLDER, target)));
    }
    LOG.info("Saved the Nixie layouts of \"{}\" to {}", emulator.getName(), target.getAbsolutePath());
  }

  private static boolean isLookChanged(@NonNull NixieLayout before, @NonNull NixieLayout after) {
    return isChanged(before.getDmdStyle(), after.getDmdStyle()) || isChanged(before.getSegmentStyle(), after.getSegmentStyle())
        || isChanged(before.getTint(), after.getTint()) || isChanged(before.getGlassImage(), after.getGlassImage());
  }

  private static boolean isChanged(@Nullable String before, @Nullable String after) {
    return after != null && !after.equalsIgnoreCase(before);
  }

  private static void validate(@NonNull NixieLayout layout) {
    if (layout.getDmdStyle() != null && !NixieSettings.DMD_STYLES.contains(layout.getDmdStyle())
        || layout.getSegmentStyle() != null && !NixieSettings.SEGMENT_STYLES.contains(layout.getSegmentStyle())
        || layout.getTint() != null && !layout.getTint().matches("#[0-9a-fA-F]{6}")
        || layout.getRenderer() != null && !RENDERERS.contains(layout.getRenderer())) {
      throw new IllegalArgumentException("Invalid Nixie settings.");
    }
  }

  /** the custom folder if it has layouts, otherwise the one of the plugin */
  @Nullable
  private File getLayoutFolder(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    File custom = getCustomFolder(emulator, values);
    if (custom != null && !listLayouts(custom).isEmpty()) {
      return custom;
    }
    for (File parent : Arrays.asList(emulator.getInstallationFolder(), vpxSettingsService.getPrefFolder(emulator))) {
      File folder = parent != null ? new File(parent, "plugins/nixie/layouts") : null;
      if (folder != null && !listLayouts(folder).isEmpty()) {
        return folder;
      }
    }
    return null;
  }

  @Nullable
  private static File getCustomFolder(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    return VpxPluginFolders.folderValue(values, SECTION, LAYOUT_FOLDER, emulator.getInstallationFolder());
  }

  @NonNull
  private static File getStudioFolder(@NonNull File ini) {
    return new File(ini.getAbsoluteFile().getParentFile(), STUDIO_FOLDER);
  }

  @NonNull
  static File getTableLayoutFile(@NonNull Game game) {
    return new File(game.getGameFile().getParentFile(), FilenameUtils.getBaseName(game.getGameFile().getName()) + ".nix");
  }

  private static void readFolder(@NonNull File folder, @NonNull NixieLayout layout) throws IOException {
    NixieLayoutFile.Values values = new NixieLayoutFile.Values();
    for (File file : listLayouts(folder)) {
      NixieLayoutFile.read(read(file), values);
    }
    values.writeTo(layout);
  }

  @NonNull
  private static List<File> listLayouts(@NonNull File folder) {
    return list(folder, ".nix");
  }

  @NonNull
  private static List<String> getGlassImages(@NonNull File folder) {
    return list(folder, ".webp").stream().map(File::getName).filter(n -> n.toLowerCase(Locale.ROOT).startsWith("glass")).toList();
  }

  @NonNull
  private static List<File> list(@NonNull File folder, @NonNull String suffix) {
    File[] files = folder.listFiles((dir, name) -> name.toLowerCase(Locale.ROOT).endsWith(suffix));
    return files != null ? Arrays.stream(files).filter(File::isFile).sorted().toList() : List.of();
  }

  /** @param image the path as written in a layout of the folder */
  @NonNull
  private static String toLayoutPath(@NonNull File folder, @NonNull String image) {
    return toLayoutPath(folder.toPath().resolve(image).normalize().toFile());
  }

  @NonNull
  private static String toLayoutPath(@NonNull File file) {
    return file.getAbsolutePath().replace('\\', '/');
  }

  @NonNull
  private static String read(@NonNull File file) throws IOException {
    // not strict: a comment in another encoding must not fail
    return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
  }

  private static void write(@NonNull File file, @NonNull String text) throws IOException {
    Files.writeString(file.toPath(), text, StandardCharsets.UTF_8);
  }

  //------------------------------------------- priorities ------------------------------------------------------------

  /**
   * @return true if the ini of the table sets which plugin draws its ScoreView, so that the priorities in the
   * VPinballX.ini do not matter
   */
  public boolean isTableRendererSet(@NonNull GameEmulator emulator, @NonNull Game game) throws IOException {
    return getTableRenderer(emulator, game, vpxSettingsService.getIniValues(emulator)) != null;
  }

  /**
   * Gives B2S a higher priority than Nixie on the ScoreView of the table, in the ini of the table. PUP stays the first
   * renderer if it is.
   *
   * @return false if B2S is drawn before Nixie already
   */
  public boolean prioritizeB2S(@NonNull GameEmulator emulator, @NonNull Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (VpxSettingsCheckService.checkScoreView(values, emulator, game).hasB2SBeforeNixie()) {
      return false;
    }
    saveTableRenderer(emulator, game, values, NixieSettings.RENDERER_B2S, null, true);
    return true;
  }

  /**
   * Gives Nixie a higher priority than B2S on the ScoreView of the table, in the ini of the table. PUP stays the first
   * renderer if it is.
   *
   * @return false if Nixie is drawn before B2S already
   */
  public boolean prioritizeNixie(@NonNull GameEmulator emulator, @NonNull Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (!VpxSettingsCheckService.checkScoreView(values, emulator, game).hasB2SBeforeNixie()) {
      return false;
    }
    saveTableRenderer(emulator, game, values, NixieSettings.RENDERER_NIXIE, null, true);
    return true;
  }

  /** @return null if the ini of the table does not set a priority of the plugins */
  @Nullable
  private static String getTableRenderer(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull Map<String, Map<String, String>> values) throws IOException {
    File ini = game.getEffectiveIniFile();
    Map<String, String> section = ini.isFile() ? VpxIni.readValues(ini).getOrDefault(sectionKey(), Map.of()) : Map.of();
    if (getPriorityKeys(emulator, VpxSettingsService.mergeTableIniValues(values, game)).stream().noneMatch(key -> section.containsKey(key.toLowerCase(Locale.ROOT)))) {
      return null;
    }
    DisplayCheck scoreView = VpxSettingsCheckService.checkScoreView(values, emulator, game);
    if (scoreView.isPupFirst()) {
      return NixieSettings.RENDERER_PUP;
    }
    return scoreView.hasB2SBeforeNixie() ? NixieSettings.RENDERER_B2S : NixieSettings.RENDERER_NIXIE;
  }

  private void saveTableRenderer(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull Map<String, Map<String, String>> values,
                                 @Nullable String renderer, @Nullable String before, boolean keepPup) throws IOException {
    if (renderer == null ? before == null : renderer.equals(before)) {
      return;
    }
    checkVpxNotRunning();
    // the ini of the table can enable another backglass plugin
    Map<String, Map<String, String>> tableValues = VpxSettingsService.mergeTableIniValues(values, game);
    game.updateTableIni(ini -> {
      Map<String, String> section = ini.isFile() ? VpxIni.readValues(ini).getOrDefault(sectionKey(), Map.of()) : Map.of();
      Map<String, String> priorities = new LinkedHashMap<>();
      if (renderer != null) {
        priorities.putAll(getPriorities(emulator, merge(tableValues, section), renderer, keepPup));
      }
      else {
        // VPX uses the VPinballX.ini for empty values
        for (String key : getPriorityKeys(emulator, tableValues)) {
          if (section.containsKey(key.toLowerCase(Locale.ROOT))) {
            priorities.put(key, "");
          }
        }
      }
      if (!ini.isFile()) {
        StringBuilder text = new StringBuilder("[" + DisplayWindow.ScoreView.name() + "]\r\n");
        priorities.forEach((key, value) -> text.append(key).append(" = ").append(value).append("\r\n"));
        write(ini, text.toString());
        return true;
      }
      return VpxIni.setValues(ini, DisplayWindow.ScoreView.name(), priorities);
    });
    LOG.info("Set the ScoreView renderer of \"{}\" to {}", game.getGameDisplayName(), renderer);
  }

  /** the keys of the backglass plugin that is used, of Nixie and PUP */
  @NonNull
  private static List<String> getPriorityKeys(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    return VpxSettingsCheckService.getPriorityKeys(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView, RENDERERS);
  }

  /** all values are set, so that a table ini does not depend on later changes of the VPinballX.ini */
  @NonNull
  private static Map<String, String> getPriorities(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values,
                                                   @NonNull String renderer, boolean keepPup) {
    Map<String, String> priorities = new LinkedHashMap<>();
    VpxSettingsCheckService.rankScoreView(checkScoreView(emulator, values), renderer, keepPup).forEach((id, priority) ->
        priorities.put(VpxSettingsCheckService.getPriorityKey(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView, id), String.valueOf(priority)));
    return priorities;
  }

  @NonNull
  private static DisplayCheck checkScoreView(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    return VpxSettingsCheckService.checkDisplay(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView);
  }

  @NonNull
  private static Map<String, Map<String, String>> merge(@NonNull Map<String, Map<String, String>> values, @NonNull Map<String, String> tableSection) {
    Map<String, String> section = new HashMap<>(values.getOrDefault(sectionKey(), Map.of()));
    section.putAll(tableSection);
    Map<String, Map<String, String>> merged = new HashMap<>(values);
    merged.put(sectionKey(), section);
    return merged;
  }

  @NonNull
  private static String sectionKey() {
    return DisplayWindow.ScoreView.name().toLowerCase(Locale.ROOT);
  }

  private static void checkSupported(@NonNull GameEmulator emulator) {
    if (!emulator.isVpxEmulator() || !EmulatorVersion.isVpx109CommandLine(emulator.getEmulatorVersion())) {
      throw new IllegalStateException("The Nixie plugin needs VPX 10.9 or newer.");
    }
  }

  @NonNull
  private File requireWritableIni(@NonNull GameEmulator emulator) {
    File ini = vpxSettingsService.findIniFile(emulator);
    if (ini == null || !ini.isFile()) {
      throw new IllegalStateException("No VPinballX.ini found for \"" + emulator.getName() + "\". Start VPX once to create it.");
    }
    checkVpxNotRunning();
    return ini;
  }

  private void checkVpxNotRunning() {
    if (vpxSettingsService.isVpxRunning()) {
      throw new IllegalStateException("VPX is running and overwrites its settings when it exits. Close it first.");
    }
  }
}
