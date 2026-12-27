package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.restclient.vpx.NixieLayout;
import de.mephisto.vpin.restclient.vpx.NixieSettings;
import de.mephisto.vpin.restclient.vpx.NixieTableLayout;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayCheck;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.DisplayWindow;
import de.mephisto.vpin.restclient.vpx.VpxSettingsCheck.RendererPriority;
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
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The score displays of the Nixie plugin of VPX 10.9. The plugin uses the first of these with a layout for the window:
 * {@code <table>.nix}, {@code <folder>.nix} next to the table, the {@code LayoutFolder} of the VPinballX.ini and the
 * layouts of the plugin. A custom source hides the following ones, so it always gets all their layouts.
 */
@Service
public class NixieLayoutService {
  private final static Logger LOG = LoggerFactory.getLogger(NixieLayoutService.class);

  static final String SECTION = "Plugin.Nixie";
  static final String LAYOUT_FOLDER = "LayoutFolder";
  /** next to the VPinballX.ini, so that it survives updates of VPX */
  static final String STUDIO_FOLDER = "NixieLayouts";
  private static final int MAX_PRIORITY = 100;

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

    File folder = getLayoutFolder(emulator, values);
    File customFolder = getCustomFolder(values);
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
      if (file != null) {
        table.setCustom(true);
        table.setPath(file.getAbsolutePath());
        NixieLayoutFile.Values layoutValues = new NixieLayoutFile.Values();
        NixieLayoutFile.read(read(file), layoutValues);
        layoutValues.writeTo(table);
        settings.setTableLayout(NixieLayoutFile.readTableLayout(read(file)));
        settings.setTableLayoutCustom(settings.getTableLayout() != null);
        settings.setTableLayoutEditable(settings.getTableLayout() != null);
      }
      else if (folder != null) {
        readFolder(folder, table);
      }
      settings.setLcdTable(VideoDisplays.isLcdTable(game));
      settings.setOwnLayout(VideoDisplays.hasOwnLayout(game));
      if (file == null) {
        settings.setTableLayout(getSuggestedLayout(game));
        settings.setTableLayoutEditable(true);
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
      saveTableRenderer(emulator, game, values, layout.getRenderer(), before.getRenderer());
    }
    else if (layout.getRenderer() != null && !layout.getRenderer().equals(before.getRenderer())) {
      File ini = requireWritableIni(emulator);
      VpxIni.setValues(ini, DisplayWindow.ScoreView.name(), getPriorities(emulator, VpxIni.readValues(ini), layout.getRenderer()));
      LOG.info("{} has the highest ScoreView priority in {}", layout.getRenderer(), ini.getAbsolutePath());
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
      saveTableRenderer(emulator, game, values, null, getTableRenderer(emulator, game, values));
      return;
    }
    File custom = getCustomFolder(values);
    if (custom != null) {
      File ini = requireWritableIni(emulator);
      VpxIni.setValues(ini, SECTION, Map.of(LAYOUT_FOLDER, ""));
      LOG.info("Reset the {} of {}", LAYOUT_FOLDER, ini.getAbsolutePath());
      if (custom.equals(getStudioFolder(ini))) {
        FileUtils.deleteDirectory(custom);
      }
    }
  }

  //------------------------------------------- layout with a single display ------------------------------------------

  @NonNull
  private static NixieTableLayout getSuggestedLayout(@NonNull Game game) {
    VideoDisplays.VideoDisplay display = VideoDisplays.getRomDisplay(game);
    if (display == null) {
      return NixieTableLayout.of(1920, 1080, NixieTableLayout.STYLE_LCD);
    }
    // the panels are video sources for Nixie too, so the styles of DMDs can't be used
    return NixieTableLayout.of(display.width(), display.height(), display.panel() ? NixieTableLayout.STYLE_LCD : NixieTableLayout.STYLE_CRT);
  }

  /**
   * Writes the layout file (.nix) of the table with a single display.
   *
   * @throws IllegalStateException if the existing file has more than that, it is never replaced
   */
  public void saveTableLayout(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull NixieTableLayout layout) throws IOException {
    checkSupported(emulator);
    validate(layout);
    File source = VideoDisplays.findLayoutFile(game);
    String former = source != null ? read(source) : null;
    if (former != null && NixieLayoutFile.readTableLayout(former) == null) {
      throw new IllegalStateException("\"" + source.getName() + "\" has more than a single display and is not replaced.");
    }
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
      NixieTableLayout current = former != null ? NixieLayoutFile.readTableLayout(former) : null;
      if (current == null || !layout.getBackgroundImage().equals(current.getBackgroundImage())) {
        throw new IllegalArgumentException("The background image \"" + layout.getBackgroundImage() + "\" has not been uploaded.");
      }
      picture = new File(file.getParentFile(), NixieLayoutFile.fileName(layout.getBackgroundImage()));
    }
    write(file, NixieLayoutFile.writeTableLayout(layout, former));
    deletePictures(game, picture);
    LOG.info("Saved the display layout of \"{}\" to {}", game.getGameDisplayName(), file.getAbsolutePath());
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
    if (!NixieTableLayout.SCREEN_STYLES.contains(layout.getStyle()) && !NixieSettings.DMD_STYLES.contains(layout.getStyle())) {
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
      text = NixieLayoutFile.join(texts, image -> toLayoutPath(folder.toPath().resolve(image).normalize().toFile()));
    }
    String glassPath = layout.getGlassImage() != null ? toLayoutPath(new File(folder, layout.getGlassImage())) : null;
    write(file, NixieLayoutFile.apply(text, layout, glassPath));
    LOG.info("Saved the Nixie layouts of \"{}\" to {}", game.getGameDisplayName(), file.getAbsolutePath());
  }

  private void saveGlobalLayouts(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values, @NonNull File folder,
                                 @NonNull NixieLayout layout) throws IOException {
    File target = folder;
    File ini = null;
    if (!folder.equals(getCustomFolder(values))) {
      ini = requireWritableIni(emulator);
      target = getStudioFolder(ini);
      FileUtils.copyDirectory(folder, target);
    }
    for (File file : listLayouts(target)) {
      write(file, NixieLayoutFile.apply(read(file), layout, layout.getGlassImage() != null ? "./" + layout.getGlassImage() : null));
    }
    if (ini != null) {
      VpxIni.setValues(ini, SECTION, Map.of(LAYOUT_FOLDER, target.getAbsolutePath()));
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
        || layout.getRenderer() != null && !List.of(NixieSettings.RENDERER_B2S, NixieSettings.RENDERER_NIXIE).contains(layout.getRenderer())) {
      throw new IllegalArgumentException("Invalid Nixie settings.");
    }
  }

  /** the custom folder if it has layouts, otherwise the one of the plugin */
  @Nullable
  private File getLayoutFolder(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    File custom = getCustomFolder(values);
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
  private static File getCustomFolder(@NonNull Map<String, Map<String, String>> values) {
    String folder = values.getOrDefault(SECTION.toLowerCase(Locale.ROOT), Map.of()).get(LAYOUT_FOLDER.toLowerCase(Locale.ROOT));
    return folder != null && !folder.isBlank() ? new File(folder.strip()) : null;
  }

  @NonNull
  private static File getStudioFolder(@NonNull File ini) {
    return new File(ini.getAbsoluteFile().getParentFile(), STUDIO_FOLDER);
  }

  @NonNull
  private static File getTableLayoutFile(@NonNull Game game) {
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
   * Gives B2S the highest priority on the ScoreView of the table, in the ini of the table.
   *
   * @return false if B2S is drawn before Nixie already
   */
  public boolean prioritizeB2S(@NonNull GameEmulator emulator, @NonNull Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (VpxSettingsCheckService.checkScoreView(values, emulator, game).hasB2SBeforeNixie()) {
      return false;
    }
    saveTableRenderer(emulator, game, values, NixieSettings.RENDERER_B2S, NixieSettings.RENDERER_NIXIE);
    return true;
  }

  /**
   * Gives Nixie the highest priority on the ScoreView of the table, in the ini of the table.
   *
   * @return false if Nixie is drawn before B2S already
   */
  public boolean prioritizeNixie(@NonNull GameEmulator emulator, @NonNull Game game) throws IOException {
    checkSupported(emulator);
    Map<String, Map<String, String>> values = vpxSettingsService.getIniValues(emulator);
    if (!VpxSettingsCheckService.checkScoreView(values, emulator, game).hasB2SBeforeNixie()) {
      return false;
    }
    saveTableRenderer(emulator, game, values, NixieSettings.RENDERER_NIXIE, NixieSettings.RENDERER_B2S);
    return true;
  }

  /** @return null if the ini of the table does not set a priority of the two plugins */
  @Nullable
  private static String getTableRenderer(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull Map<String, Map<String, String>> values) throws IOException {
    File ini = game.getEffectiveIniFile();
    Map<String, String> section = ini.isFile() ? VpxIni.readValues(ini).getOrDefault(sectionKey(), Map.of()) : Map.of();
    if (getPriorityKeys(emulator, VpxSettingsService.mergeTableIniValues(values, game)).stream().noneMatch(key -> section.containsKey(key.toLowerCase(Locale.ROOT)))) {
      return null;
    }
    return VpxSettingsCheckService.checkScoreView(values, emulator, game).hasB2SBeforeNixie() ? NixieSettings.RENDERER_B2S : NixieSettings.RENDERER_NIXIE;
  }

  private void saveTableRenderer(@NonNull GameEmulator emulator, @NonNull Game game, @NonNull Map<String, Map<String, String>> values,
                                 @Nullable String renderer, @Nullable String before) throws IOException {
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
        priorities.putAll(getPriorities(emulator, merge(tableValues, section), renderer));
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

  /** the keys of the backglass plugin that is used and of Nixie */
  @NonNull
  private static List<String> getPriorityKeys(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values) {
    return VpxSettingsCheckService.getPriorityKeys(values, emulator.getEmulatorVersion(), DisplayWindow.ScoreView,
        List.of(NixieSettings.RENDERER_B2S, NixieSettings.RENDERER_NIXIE));
  }

  /** both values are set, so that a table ini does not depend on later changes of the VPinballX.ini */
  @NonNull
  private static Map<String, String> getPriorities(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values, @NonNull String renderer) {
    boolean b2s = NixieSettings.RENDERER_B2S.equals(renderer);
    String other = b2s ? NixieSettings.RENDERER_NIXIE : NixieSettings.RENDERER_B2S;
    int highest = checkScoreView(emulator, values).getRenderers().stream().filter(r -> !renderer.equals(r.getId()))
        .mapToInt(RendererPriority::getEffectivePriority).max().orElse(0);
    int priority = Math.min(Math.max(highest, 0) + 1, MAX_PRIORITY);
    Map<String, String> priorities = new LinkedHashMap<>();
    String version = emulator.getEmulatorVersion();
    priorities.put(VpxSettingsCheckService.getPriorityKey(values, version, DisplayWindow.ScoreView, renderer), String.valueOf(priority));
    priorities.put(VpxSettingsCheckService.getPriorityKey(values, version, DisplayWindow.ScoreView, other), String.valueOf(Math.min(Math.max(getPriority(emulator, values, other), 0), priority - 1)));
    return priorities;
  }

  private static int getPriority(@NonNull GameEmulator emulator, @NonNull Map<String, Map<String, String>> values, @NonNull String renderer) {
    return checkScoreView(emulator, values).getRenderers().stream().filter(r -> renderer.equals(r.getId()))
        .mapToInt(RendererPriority::getEffectivePriority).findFirst().orElse(0);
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
