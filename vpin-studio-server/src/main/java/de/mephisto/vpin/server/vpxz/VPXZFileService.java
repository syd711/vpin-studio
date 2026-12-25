package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.commons.fx.ImageUtil;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import de.mephisto.vpin.restclient.preferences.VPXZSettings;
import de.mephisto.vpin.restclient.util.ZipUtil;
import de.mephisto.vpin.restclient.vpxz.VPXZFileInfoFactory;
import de.mephisto.vpin.restclient.vpxz.VPXZPackageInfo;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.frontend.WheelAugmenter;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.resources.ResourceLoader;
import de.mephisto.vpin.server.util.PngFrameCapture;
import de.mephisto.vpin.server.vpinmame.VPinMameRomAliasService;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import net.lingala.zip4j.ZipFile;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Determines the content of a .vpxz file and writes its metadata entries.
 * <p>
 * Layout of a .vpxz file (the folder layout of a table on VPX standalone):
 * <pre>
 *   &lt;table&gt;.vpx, .directb2s, .vbs, .ini, .pov, .res, &lt;table&gt;.png (wheel)
 *   pinmame/roms, pinmame/nvram, pinmame/cfg, pinmame/altcolor/&lt;rom&gt;/, pinmame/altsound/&lt;rom&gt;/, pinmame/alias.txt
 *   music/
 *   table-details.json, package-info.json
 * </pre>
 */
@Service
public class VPXZFileService {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZFileService.class);

  private final static JsonMapper objectMapper = JsonMapper.builder()
      .enable(SerializationFeature.INDENT_OUTPUT)
      .enable(SerializationFeature.ORDER_MAP_ENTRIES_BY_KEYS)
      .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
      .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
      .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
      .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
      .build();

  private final static String MAME_FOLDER = "pinmame";

  private static final int TARGET_WHEEL_SIZE_WIDTH = 300;

  /**
   * A file that goes into the .vpxz file.
   */
  public record VpxzEntry(@NonNull File file, @NonNull String archiveName) {
  }

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private MusicService musicService;

  /**
   * Collects the table files that go into the .vpxz file and records them in the package info.
   * The metadata entries (table details, wheel, package info) are written separately by {@link #writeMetadata}.
   *
   * @param vpxStandaloneFile the path of a VPX standalone script, relative to {@link VPXZService#VPX_SCRIPTS_FOLDER}
   */
  @NonNull
  public List<VpxzEntry> collectEntries(@NonNull VPXZPackageInfo packageInfo, @NonNull VPXZSettings vpxzSettings,
                                        @Nullable String vpxStandaloneFile, @NonNull Game game) {
    List<VpxzEntry> entries = new ArrayList<>();
    String baseName = FilenameUtils.getBaseName(game.getGameFileName());

    File romFile = folderLookupService.getRomFile(game);
    if (vpxzSettings.isRom() && isFile(romFile)) {
      packageInfo.setRom(VPXZFileInfoFactory.create(romFile));
      entries.add(new VpxzEntry(romFile, MAME_FOLDER + "/roms/" + romFile.getName()));
    }

    File nvRamFile = folderLookupService.getNvRamFile(game);
    if (vpxzSettings.isNvRam() && isFile(nvRamFile)) {
      packageInfo.setNvRam(VPXZFileInfoFactory.create(nvRamFile));
      entries.add(new VpxzEntry(nvRamFile, MAME_FOLDER + "/nvram/" + nvRamFile.getName()));
    }

    File povFile = game.getPOVFile();
    if (vpxzSettings.isPov() && isFile(povFile)) {
      packageInfo.setPov(VPXZFileInfoFactory.create(povFile));
      entries.add(new VpxzEntry(povFile, povFile.getName()));
    }

    File resFile = game.getResFile();
    if (vpxzSettings.isRes() && isFile(resFile)) {
      packageInfo.setRes(VPXZFileInfoFactory.create(resFile));
      entries.add(new VpxzEntry(resFile, resFile.getName()));
    }

    // a VPX standalone script replaces the table's own .vbs file, both are stored as <table>.vbs
    File vpxStandalone = resolveVpxStandaloneFile(vpxStandaloneFile);
    if (vpxStandalone != null) {
      packageInfo.setVbs(VPXZFileInfoFactory.create(vpxStandalone));
      entries.add(new VpxzEntry(vpxStandalone, baseName + ".vbs"));
    }
    else {
      // may be in the user or scripts folder or named after the folder
      File vbsFile = game.getEffectiveVBSFile();
      if (vpxzSettings.isVbs() && isFile(vbsFile)) {
        packageInfo.setVbs(VPXZFileInfoFactory.create(vbsFile));
        entries.add(new VpxzEntry(vbsFile, baseName + ".vbs"));
      }
    }

    // may be the ini of a VPX profile or of the folder, the profile does not exist on the other device
    File iniFile = game.getEffectiveIniFile();
    if (vpxzSettings.isIni() && isFile(iniFile)) {
      packageInfo.setIni(VPXZFileInfoFactory.create(iniFile));
      entries.add(new VpxzEntry(iniFile, baseName + ".ini"));
    }

    // the table itself is always included
    File gameFile = game.getGameFile();
    if (isFile(gameFile)) {
      packageInfo.setVpx(VPXZFileInfoFactory.create(gameFile));
      entries.add(new VpxzEntry(gameFile, gameFile.getName()));
    }

    File cfgFile = folderLookupService.getCfgFile(game);
    if (isFile(cfgFile)) {
      packageInfo.setCfg(VPXZFileInfoFactory.create(cfgFile));
      entries.add(new VpxzEntry(cfgFile, MAME_FOLDER + "/cfg/" + cfgFile.getName()));
    }

    File directB2SFile = game.getDirectB2SFile();
    if (vpxzSettings.isDirectB2S() && isFile(directB2SFile)) {
      packageInfo.setDirectB2S(VPXZFileInfoFactory.create(directB2SFile));
      entries.add(new VpxzEntry(directB2SFile, baseName + ".directb2s"));
    }

    if (vpxzSettings.isAltColor()) {
      List<File> altColorFiles = new ArrayList<>();
      for (File altColorFolder : altColorService.getAltColorFolders(game)) {
        if (altColorFolder == null || !altColorFolder.isDirectory()) {
          continue;
        }
        for (File file : listFiles(altColorFolder)) {
          entries.add(new VpxzEntry(file, MAME_FOLDER + "/altcolor/" + altColorFolder.getName() + "/" + relativize(altColorFolder, file)));
          altColorFiles.add(file);
        }
      }
      if (!altColorFiles.isEmpty()) {
        packageInfo.setAltColor(VPXZFileInfoFactory.create(altColorFiles.getFirst().getParentFile(), altColorFiles));
      }
    }

    File altSoundFolder = vpxzSettings.isAltSound() ? altSoundService.getAltSoundFolder(game) : null;
    if (altSoundFolder != null && altSoundFolder.isDirectory()) {
      List<File> files = listFiles(altSoundFolder);
      for (File file : files) {
        entries.add(new VpxzEntry(file, MAME_FOLDER + "/altsound/" + altSoundFolder.getName() + "/" + relativize(altSoundFolder, file)));
      }
      if (!files.isEmpty()) {
        packageInfo.setAltSound(VPXZFileInfoFactory.create(altSoundFolder, files));
      }
    }

    File musicFolder = vpxzSettings.isMusic() ? folderLookupService.getUsedMusicFolder(game) : null;
    if (musicFolder != null) {
      List<File> files = musicService.getMp3Files(game);
      for (File file : files) {
        entries.add(new VpxzEntry(file, "music/" + relativize(musicFolder, file)));
      }
      if (!files.isEmpty()) {
        packageInfo.setMusic(VPXZFileInfoFactory.create(musicFolder, files));
      }
    }

    return entries;
  }

  @NonNull
  private static List<File> listFiles(@NonNull File folder) {
    List<File> files = new ArrayList<>(FileUtils.listFiles(folder, null, true));
    files.sort(Comparator.comparing(File::getAbsolutePath));
    return files;
  }

  @NonNull
  private static String relativize(@NonNull File folder, @NonNull File file) {
    return folder.toPath().relativize(file.toPath()).toString().replace('\\', '/');
  }

  /**
   * @return the size of all table files of the .vpxz file, used to calculate the progress
   */
  public static long getTotalSize(@NonNull List<VpxzEntry> entries) {
    long total = 0;
    for (VpxzEntry entry : entries) {
      total += entry.file().length();
    }
    return total;
  }

  /**
   * The script names come from the client: only files inside the scripts folder are accepted.
   */
  @Nullable
  File resolveVpxStandaloneFile(@Nullable String vpxStandaloneFile) {
    if (StringUtils.isBlank(vpxStandaloneFile)) {
      return null;
    }
    try {
      File scriptsFolder = new File(VPXZService.VPX_SCRIPTS_FOLDER).getCanonicalFile();
      File script = new File(scriptsFolder, vpxStandaloneFile).getCanonicalFile();
      if (!script.toPath().startsWith(scriptsFolder.toPath()) || !script.isFile()) {
        LOG.error("Invalid VPX standalone script \"{}\"", vpxStandaloneFile);
        return null;
      }
      return script;
    }
    catch (IOException e) {
      LOG.error("Invalid VPX standalone script \"{}\": {}", vpxStandaloneFile, e.getMessage());
      return null;
    }
  }

  /**
   * Writes table-details.json, the wheel icon and package-info.json.
   */
  public void writeMetadata(@NonNull ZipFile zipOut, @NonNull Game game, @NonNull TableDetails tableDetails, @NonNull VPXZPackageInfo packageInfo) throws IOException {
    if (StringUtils.isEmpty(tableDetails.getGameFileName())) {
      tableDetails.setGameFileName(game.getGameFileName());
    }
    if (StringUtils.isEmpty(tableDetails.getGameName())) {
      tableDetails.setGameName(game.getGameName());
      tableDetails.setGameDisplayName(game.getGameDisplayName());
    }
    zipJson(zipOut, objectMapper.writeValueAsString(tableDetails), TableDetails.ARCHIVE_FILENAME);
    zipWheel(zipOut, game);
    zipAlias(zipOut, game);
    zipJson(zipOut, objectMapper.writeValueAsString(packageInfo), VPXZPackageInfo.PACKAGE_INFO_JSON_FILENAME);
  }

  /**
   * The table starts PinMAME with the alias, so the ROM is only found with the alias file of the PinMAME plugin next to it.
   */
  private void zipAlias(ZipFile zipOut, Game game) throws IOException {
    if (StringUtils.isBlank(game.getRomAlias()) || StringUtils.isBlank(game.getRom())) {
      return;
    }
    File tmp = File.createTempFile("alias", ".txt");
    try {
      Files.writeString(tmp.toPath(), game.getRomAlias().trim() + "," + game.getRom().trim() + "\r\n");
      ZipUtil.zipFileUnencrypted(tmp, VPinMameRomAliasService.TABLE_ALIAS_FILE, zipOut);
    }
    finally {
      deleteTempFile(tmp);
    }
  }

  private void zipJson(ZipFile zipOut, String json, String archiveName) throws IOException {
    File tmp = File.createTempFile(FilenameUtils.getBaseName(archiveName), ".json");
    try {
      Files.write(tmp.toPath(), json.getBytes());
      ZipUtil.zipFileUnencrypted(tmp, archiveName, zipOut);
    }
    finally {
      deleteTempFile(tmp);
    }
  }

  private void zipWheel(ZipFile zipOut, Game game) throws IOException {
    String wheelImageName = FilenameUtils.getBaseName(game.getGameFileName()) + ".png";
    BufferedImage image = null;
    try {
      //store wheel icon as archive preview
      File mediaFile = frontendService.getWheelImage(game);
      if (mediaFile != null && mediaFile.exists()) {
        //do not archive augmented icons
        WheelAugmenter augmenter = new WheelAugmenter(mediaFile);
        if (augmenter.getBackupWheelIcon().exists()) {
          mediaFile = augmenter.getBackupWheelIcon();
        }

        BufferedImage wheel;
        if (FilenameUtils.getExtension(mediaFile.getName()).equalsIgnoreCase("apng")) {
          wheel = ImageIO.read(new ByteArrayInputStream(PngFrameCapture.captureFirstFrame(mediaFile)));
        }
        else {
          wheel = ImageUtil.loadImage(mediaFile);
        }
        image = ImageUtil.resizeImage(wheel, TARGET_WHEEL_SIZE_WIDTH);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to write original wheel png as thumbnail, using empty wheel instead: {}", e.getMessage());
      image = ResourceLoader.getResource("avatar-default.png");
    }

    if (image == null) {
      // no wheel icon
      return;
    }

    File tmp = File.createTempFile("wheel", ".png");
    try {
      ImageUtil.write(image, tmp);
      ZipUtil.zipFileUnencrypted(tmp, wheelImageName, zipOut);
    }
    finally {
      deleteTempFile(tmp);
    }
  }

  private static boolean isFile(@Nullable File file) {
    return file != null && file.isFile();
  }

  private static void deleteTempFile(File tmp) {
    if (tmp.exists() && !tmp.delete()) {
      tmp.deleteOnExit();
    }
  }
}
