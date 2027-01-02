package de.mephisto.vpin.restclient.util;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.backups.VpaArchiveUtil;
import de.mephisto.vpin.restclient.directb2s.BackglassFileType;
import de.mephisto.vpin.restclient.frontend.EmulatorType;
import de.mephisto.vpin.restclient.frontend.VPinScreen;
import de.mephisto.vpin.restclient.frontend.VpxMediaFiles;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import net.sf.sevenzipjbinding.IInArchive;
import net.sf.sevenzipjbinding.SevenZip;
import net.sf.sevenzipjbinding.impl.RandomAccessFileInStream;
import net.sf.sevenzipjbinding.simple.ISimpleInArchiveItem;
import net.sf.sevenzipjbinding.util.ByteArrayStream;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.lang.invoke.MethodHandles;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static de.mephisto.vpin.restclient.util.FileUtils.isFileBelowFolder;

public class UploaderAnalysis {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
  private final static List<String> romSuffixes = Arrays.asList("bin", "rom", "cpu", "snd", "dat", "s2", "l1", "ic1", "ic2", "ic3", "tcm13");
  private final static List<String> altColorSuffixes = Arrays.asList("vni", "crz", "pal", "pac", "cromc");
  private final static List<String> mediaSuffixes = Arrays.asList("mp3", "png", "apng", "jpg", "mp4");
  private final static List<String> musicSuffixes = Arrays.asList("mp3", "ogg", "wav");
  private final static List<String> videoSuffixes = Arrays.asList("mp4", "mkv");

  public final static String PAL_SUFFIX = "pal";
  public final static String VNI_SUFFIX = "vni";
  public final static String PAC_SUFFIX = "pac";
  public final static String SERUM_SUFFIX = "cRZ";
  public final static String CROMC_SUFFIX = "cROMc";
  public final static String NVRAM_SUFFIX = "nv";
  public final static String FPL_SUFFIX = "fpl";
  public final static String CFG_SUFFIX = "cfg";
  public final static String BAM_CFG_SUFFIX = "cfg";
  /**
   * Settings of the Godot games VPMU runs (e.g. Winchester Mystery House). The file belongs next to the ROM, not into the cfg folder.
   */
  public final static String GODOT_OVERRIDE_CFG = "override.cfg";
  public final static String PINMAME_FOLDER = "pinmame";

  private final File file;

  private final List<String> fileNamesWithPath = new ArrayList<>();
  private final List<String> foldersWithPath = new ArrayList<>();
  private List<String> excludedFiles = new ArrayList<>();
  private List<String> excludedFolders = new ArrayList<>();

  private String readme;
  private ISimpleInArchiveItem pendingReadmeItem;
  private String pendingReadmeName;
  private boolean supportPupPacks;
  private String pupFolder;

  public UploaderAnalysis(boolean supportPupPacks, File file) {
    this(supportPupPacks, file, null);
  }

  public UploaderAnalysis(boolean supportPupPacks, File file, String password) {
    this.supportPupPacks = supportPupPacks;
    this.file = file;
  }

  public boolean isArchive() {
    return PackageUtil.isSupportedArchive(FilenameUtils.getExtension(file.getName()));
  }

  public void setExclusions(List<String> excludedFiles, List<String> excludedFolders) {
    this.excludedFiles = excludedFiles;
    this.excludedFolders = excludedFolders;
  }

  public List<String> getExclusions() {
    List<String> exclusions = new ArrayList<>();
    exclusions.addAll(excludedFiles);
    exclusions.addAll(excludedFolders);
    return exclusions;
  }

  public void resetExclusions() {
    this.excludedFolders.clear();
    this.excludedFiles.clear();
  }

  public List<String> getExcludedFiles() {
    return new ArrayList<>(excludedFiles);
  }

  public List<String> getExcludedFolders() {
    return new ArrayList<>(excludedFolders);
  }

  public void reset() {
    this.fileNamesWithPath.clear();
    this.foldersWithPath.clear();
  }

  private List<String> getFilteredFilenamesWithPath() {
    List<String> result = new ArrayList<>(fileNamesWithPath);

    //filter file exclusions
    this.excludedFiles.forEach(result::remove);

    //filter all entries that are below a filtered path
    this.fileNamesWithPath.forEach(fileNameWithPath -> {
      for (String excludedFolder : excludedFolders) {
        if (isFileBelowFolder(excludedFolder, fileNameWithPath)) {
          result.remove(fileNameWithPath);
        }
      }
    });
    return result;
  }

  private List<String> getFilteredFolders() {
    List<String> result = new ArrayList<>(foldersWithPath);
    this.excludedFolders.forEach(result::remove);
    return result;
  }

  public List<String> getFileNamesWithPath() {
    return new ArrayList<>(fileNamesWithPath);
  }

  public List<String> getFoldersWithPath() {
    return new ArrayList<>(foldersWithPath);
  }

  public File getFile() {
    return file;
  }

  public String getRomFromPupPack() {
    if (!supportPupPacks) {
      return null;
    }

    String pupPackRoot = getPupPackRootDirectory();
    if (pupPackRoot == null) {
      return null;
    }

    String basePath = pupPackRoot.endsWith("/") ? pupPackRoot.substring(0, pupPackRoot.length() - 1) : pupPackRoot;
    pupFolder = basePath;

    String rom = basePath;
    if (rom.contains("/")) {
      rom = rom.substring(rom.lastIndexOf("/") + 1);
    }
    return rom;
  }

  public String getMusicFolder() {
    String path = null;
    String pupPackFolder = getPupPackRootDirectory();
    String dmdPath = getDMDPath();
    String altSoundFolder = getAltSoundFolder();
    for (String filenameWithPath : getFilteredFilenamesWithPath()) {
      String suffix = FilenameUtils.getExtension(filenameWithPath);
      if (!musicSuffixes.contains(suffix)) {
        continue;
      }

      if (altSoundFolder != null && isFileBelowFolder(altSoundFolder, filenameWithPath)) {
        continue;
      }

      if (pupPackFolder != null && isFileBelowFolder(getPupPackRootDirectory(), filenameWithPath)) {
        continue;
      }

      if (dmdPath != null && filenameWithPath.contains(dmdPath)) {
        continue;
      }

      // "medias/(Audio) name.mp3" is frontend media
      if (VpxMediaFiles.isMediasFolderEntry(filenameWithPath)) {
        continue;
      }

      if (filenameWithPath.contains("/")) {
        path = filenameWithPath.substring(0, filenameWithPath.lastIndexOf("/"));
        break;
      }
    }

    if (path != null) {
      for (String filenameWithPath : getFilteredFilenamesWithPath()) {
        String suffix = FilenameUtils.getExtension(filenameWithPath);
        if (videoSuffixes.contains(suffix) && isFileBelowFolder(path, filenameWithPath)) {
          return null;
        }
      }
    }

    return path;
  }

  public String getAltSoundFolder() {
    for (String name : getFilteredFilenamesWithPath()) {
      if (name.contains("altsound.csv") || name.contains("g-sound.csv")) {
        if (name.contains("/")) {
          return name.substring(0, name.lastIndexOf("/"));
        }
        return null;
      }
    }
    return null;
  }

  public String getPUPPackFolder() {
    getRomFromPupPack();
    return pupFolder;
  }

  public String getRomFromArchive() {
    String contains = containsWithPath(".zip");
    if (contains != null) {
      String rom = contains;
      if (rom.contains("/")) {
        rom = rom.substring(rom.lastIndexOf("/") + 1);
      }
      rom = FilenameUtils.getBaseName(rom);
      LOG.info("Resolved archive ROM: " + rom);
      return rom;
    }

    return contains;
  }

  private String containsWithPath(String s) {
    List<String> sortedPaths = new ArrayList<>(getFilteredFilenamesWithPath());
    sortedPaths.sort(Comparator.comparingInt(o -> o.split("/").length));

    for (String fileName : sortedPaths) {
      if (fileName.toLowerCase().endsWith(s.toLowerCase()) && !isPerTableSamplesFile(fileName) && !isAltSoundZip(fileName)) {
        return fileName;
      }
    }
    return null;
  }

  public String getPatchFile() {
    for (String fileNameWithPath : getFilteredFilenamesWithPath()) {
      if (fileNameWithPath.endsWith(".dif")) {
        return fileNameWithPath;
      }
    }
    return null;
  }

  public String getTableFileName(String fallback) {
    String fileNameForAssetType = getFileNameForAssetType(AssetType.VPX);
    if (fileNameForAssetType == null) {
      fileNameForAssetType = getFileNameForAssetType(AssetType.VPT);
    }
    if (fileNameForAssetType == null) {
      fileNameForAssetType = getFileNameForAssetType(AssetType.FPT);
    }
    if (fileNameForAssetType == null) {
      return fallback;
    }
    return fileNameForAssetType;
  }

  public List<String> getPopperMediaFiles(VPinScreen screen) {
    if (!supportPupPacks) {
      return Collections.emptyList();
    }

    String pupPackRootDirectory = getPupPackRootDirectory();
    List<String> result = new ArrayList<>();
    for (String fileNameWithPath : getFilteredFilenamesWithPath()) {
      if (isPopperMediaFile(screen, pupPackRootDirectory, fileNameWithPath)) {
        result.add(fileNameWithPath);
      }
    }
    return result;
  }

  /**
   * @return the media files of the medias folder next to the table file (VPX 10.8.1 layout), empty if the archive has
   * no table file or no such folder
   */
  public List<String> getTableMediasFiles() {
    String tableFile = getTableFileWithPath();
    if (tableFile == null) {
      return Collections.emptyList();
    }
    String mediasFolder = getParentPath(tableFile) + VpxMediaFiles.FOLDER + "/";
    List<String> result = new ArrayList<>();
    for (String fileNameWithPath : getFilteredFilenamesWithPath()) {
      if (getParentPath(fileNameWithPath).equalsIgnoreCase(mediasFolder) && VpxMediaFiles.parse(getFileName(fileNameWithPath)) != null) {
        result.add(fileNameWithPath);
      }
    }
    return result;
  }

  public String getReadMeText() {
    return readme;
  }

  public void analyze() throws IOException {
    String suffix = FilenameUtils.getExtension(file.getName());
    if (suffix.equalsIgnoreCase(AssetType.ZIP.name())) {
      analyzeZip();
    }
    else if (suffix.equalsIgnoreCase(AssetType.VPA.name())) {
      analyzeVpa();
    }
    else if (suffix.equalsIgnoreCase(AssetType.RAR.name()) || suffix.equalsIgnoreCase("7z")) {
      analyzeRar();
    }
  }

  private void analyzeZip() throws IOException {
    long analysisStart = System.currentTimeMillis();
    FileInputStream fileInputStream = null;
    ZipInputStream zis = null;
    try {
      fileInputStream = new FileInputStream(file);
      zis = new ZipInputStream(fileInputStream);
      ZipEntry nextEntry = zis.getNextEntry();
      while (nextEntry != null) {
        analyze(zis, nextEntry, nextEntry.getName(), nextEntry.isDirectory(), nextEntry.getSize());
        zis.closeEntry();
        nextEntry = zis.getNextEntry();
      }
      zis.close();
      fileInputStream.close();
    }
    catch (Exception e) {
      LOG.error("Failed to open " + file.getAbsolutePath());
      throw e;
    }
    finally {
      if (fileInputStream != null) {
        fileInputStream.close();
      }
      LOG.info("Analysis finished, took " + (System.currentTimeMillis() - analysisStart) + " ms.");
    }
  }

  private void analyzeVpa() throws IOException {
    long analysisStart = System.currentTimeMillis();
    ZipFile zipFile = VpaArchiveUtil.createZipFile(file);
    try {
      List<FileHeader> fileHeaders = zipFile.getFileHeaders();
      for (FileHeader nextEntry : fileHeaders) {
        analyze(zipFile, nextEntry);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to open " + file.getAbsolutePath());
      throw e;
    }
    finally {
      LOG.info("Analysis finished, took " + (System.currentTimeMillis() - analysisStart) + " ms.");
      zipFile.close();
    }
  }

  private void analyzeRar() throws IOException {
    long analysisStart = System.currentTimeMillis();
    RandomAccessFile randomAccessFile = new RandomAccessFile(file, "r");
    RandomAccessFileInStream randomAccessFileStream = new RandomAccessFileInStream(randomAccessFile);
    try {
      IInArchive inArchive = SevenZip.openInArchive(null, randomAccessFileStream);
      for (ISimpleInArchiveItem item : inArchive.getSimpleInterface().getArchiveItems()) {
        analyze(inArchive, item, item.getPath(), item.isFolder(), item.getSize());
      }
      inArchive.close();
      randomAccessFileStream.close();
      randomAccessFile.close();
    }
    catch (Exception e) {
      LOG.error("Failed to open " + file.getAbsolutePath());
    }
    finally {
      randomAccessFileStream.close();
      randomAccessFile.close();
      LOG.info("Analysis finished, took " + (System.currentTimeMillis() - analysisStart) + " ms.");
    }
  }

  public void analyze(IInArchive in, ISimpleInArchiveItem archiveEntry, String name, boolean directory, long size) {
    String formattedName = name.replaceAll("\\\\", "/");
    boolean checkReadme = analyze(formattedName, directory, size);
    if (checkReadme && isReadMe(formattedName) && pendingReadmeItem == null) {
      //solid 7z/rar archives can require decompressing a large part of the archive to reach a single
      //entry, so the readme is not extracted here but deferred until after the full item scan has finished
      pendingReadmeItem = archiveEntry;
      pendingReadmeName = formattedName;
    }
  }

  public boolean hasPendingReadme() {
    return pendingReadmeItem != null;
  }

  public void extractPendingReadme() {
    if (pendingReadmeItem != null) {
      readReadme(pendingReadmeItem, pendingReadmeName);
      pendingReadmeItem = null;
      pendingReadmeName = null;
    }
  }

  private void analyze(ZipFile zipFile, FileHeader fileHeader) {
    String formattedName = fileHeader.getFileName();
    boolean checkReadme = analyze(formattedName, fileHeader.isDirectory(), fileHeader.getUncompressedSize());
    if (checkReadme) {
      if (formattedName.toLowerCase().endsWith(".txt") && formattedName.toLowerCase().contains("read")) {
        try {
          this.readme = VpaArchiveUtil.readStringFromZip(zipFile, fileHeader.getFileName());
        }
        catch (Exception e) {
          //ignore
        }
      }
    }
  }

  public void analyze(InputStream in, ZipEntry archiveEntry, String name, boolean directory, long size) {
    String formattedName = name.replaceAll("\\\\", "/");
    boolean checkReadme = analyze(formattedName, directory, size);
    if (checkReadme) {
      readReadme(in, formattedName);
    }
  }

  protected boolean analyze(String formattedName, boolean directory, long size) {
    if (formattedName.contains("_MACOSX")) {
      return false;
    }
    if (formattedName.toLowerCase().contains("scorbit")) {
      return false;
    }

    if (!directory) {
      String fileName = formattedName;
      fileNamesWithPath.add(fileName);
      // zip files are mostly bundled archives, but a zip in the pinmame/roms folder of the VPX 10.8.1 layout is a ROM, one
      // in pinmame/samples has the samples of a ROM
      if (fileName.endsWith(".zip") && !isPerTableRomFile(fileName) && !isPerTableSamplesFile(fileName)) {
        excludedFiles.add(fileName);
      }

      if (fileName.contains("/")) {
        String dir = fileName.substring(0, fileName.lastIndexOf("/"));
        if (!StringUtils.isEmpty(dir) && !foldersWithPath.contains(dir)) {
          foldersWithPath.add(dir);
        }
      }
      return true;
    }
    return false;
  }

  private String getFileName(String fileName) {
    if (fileName.contains("/")) {
      fileName = fileName.substring(fileName.lastIndexOf("/") + 1);
    }
    return fileName;
  }

  private void readReadme(InputStream in, String fileName) {
    try {
      if (fileName.toLowerCase().endsWith(".txt") && fileName.toLowerCase().contains("read")) {
        byte[] buffer = new byte[1024];
        ByteArrayOutputStream fos = new ByteArrayOutputStream();
        int len;
        while ((len = in.read(buffer)) > 0) {
          fos.write(buffer, 0, len);
        }
        fos.close();
        this.readme = fos.toString();
      }
    }
    catch (IOException e) {
      LOG.error("Failed to extract README: " + e.getMessage(), e);
    }
  }

  private void readReadme(ISimpleInArchiveItem item, String fileName) {
    try {
      if (isReadMe(fileName)) {
        ByteArrayStream fos = new ByteArrayStream(Integer.MAX_VALUE);
        item.extractSlow(fos);
        fos.close();
        this.readme = new String(fos.getBytes());
      }
    }
    catch (IOException e) {
      LOG.error("Failed to extract README: " + e.getMessage(), e);
    }
  }

  /**
   * Like {@link #getFileNameForAssetType(AssetType)}, the file named after the given base name (e.g. the ROM of the table)
   * is preferred: an archive of a VPX 10.9 table folder may hold several ROMs (parent, alternate ROMs) in pinmame/roms.
   */
  public String getFileNameForAssetType(AssetType assetType, String preferredBaseName) {
    String file = getFileNameWithPathForAssetType(assetType, preferredBaseName);
    return file != null ? getFileName(file) : null;
  }

  /**
   * Like {@link #getFileNameForAssetType(AssetType, String)}, with the path in the archive: several folders may have a file
   * of the same name, e.g. pinmame/roms and pinmame/samples.
   */
  @Nullable
  public String getFileNameWithPathForAssetType(AssetType assetType, @Nullable String preferredBaseName) {
    if (!StringUtils.isEmpty(preferredBaseName)) {
      String preferred = preferredBaseName.trim() + "." + assetType.name().toLowerCase();
      for (String file : getFilteredFilenamesWithPath()) {
        if (getFileName(file).equalsIgnoreCase(preferred) && !isPerTableSamplesFile(file) && !isAltSoundZip(file)) {
          return file;
        }
      }
    }
    String godotOverride = null;
    for (String file : getFilteredFilenamesWithPath()) {
      String fileName = getFileName(file);
      if (AssetType.INI.equals(assetType) && fileName.equalsIgnoreCase("altsound.ini")) {
        continue;
      }
      // only if there is no .cfg file of PinMAME
      if (AssetType.CFG.equals(assetType) && fileName.equalsIgnoreCase(GODOT_OVERRIDE_CFG)) {
        godotOverride = godotOverride == null ? file : godotOverride;
        continue;
      }
      if (fileName.toLowerCase().endsWith("." + assetType.name().toLowerCase()) && !isPerTableSamplesFile(file) && !isAltSoundZip(file)) {
        return file;
      }
    }
    return godotOverride;
  }

  /**
   * @return the {@link #GODOT_OVERRIDE_CFG} of the archive with its path, null if there is none
   */
  @Nullable
  public String getGodotOverrideCfg() {
    return getFilteredFilenamesWithPath().stream()
        .filter(file -> getFileName(file).equalsIgnoreCase(GODOT_OVERRIDE_CFG) && !isPackageFile(file))
        .findFirst().orElse(null);
  }

  public String getFileNameForAssetType(AssetType assetType) {
    if (AssetType.INI.equals(assetType) && getTableFileWithPath() != null) {
      // the one that is installed as table ini, not e.g. user/VPReg.ini
      List<String> names = getFileNamesForAssetType(assetType);
      return names.isEmpty() ? null : names.getFirst();
    }
    return getFileNameForAssetType(assetType, null);
  }

  public List<String> getFileNamesForAssetType(AssetType assetType) {
    if (assetType.equals(AssetType.FP_MODEL_PACK)) {
      return getFpModelPacks();
    }

    // the files of a table are the ones next to its table file: a table folder of VPX 10.9 also holds user/VPReg.ini,
    // altsound/<rom>/altsound.ini, scripts/<helper>.vbs, ... which must never become the ini or script of the table
    // the other companion files (backglass, POV, res, ...) are taken from the whole archive if there are none next to the
    // table file, bundles often keep them in folders of their own ("Tables/x.vpx", "Backglasses/x.directb2s")
    String tableFile = TABLE_COMPANION_TYPES.contains(assetType) ? getTableFileWithPath() : null;
    String tableParent = tableFile != null ? getParentPath(tableFile) : null;
    boolean scriptOrIni = AssetType.INI.equals(assetType) || AssetType.VBS.equals(assetType);
    List<String> result = collectFileNamesForAssetType(assetType, tableParent);
    if (tableParent != null && result.isEmpty() && !scriptOrIni) {
      result = collectFileNamesForAssetType(assetType, null);
    }
    if (tableFile != null && scriptOrIni) {
      return selectCompanionFiles(result, assetType, tableFile);
    }
    return result;
  }

  /**
   * @param parent only the files of this folder of the archive (with trailing '/', empty for the root), null for all
   */
  private List<String> collectFileNamesForAssetType(AssetType assetType, String parent) {
    List<String> result = new ArrayList<>();
    for (String file : getFilteredFilenamesWithPath()) {
      if (parent != null && !getParentPath(file).equalsIgnoreCase(parent)) {
        continue;
      }
      String fileName = getFileName(file);
      if (fileName.toLowerCase().endsWith("." + assetType.name().toLowerCase())) {
        // the scripts and ini files of a PUP pack, DMD or ALT sound folder are not the ones of the table
        if (parent == null && (AssetType.VBS.equals(assetType) || AssetType.INI.equals(assetType)) && isPackageFile(file)) {
          continue;
        }
        result.add(fileName);
      }
      else if (AssetType.DIRECTB2S.equals(assetType) && BackglassFileType.isBackglassFile(fileName)) {
        result.add(fileName);
      }
    }
    return result;
  }

  /**
   * @return true if the file is part of a PUP pack, a DMD bundle or an ALT sound package of the archive, which are installed
   * as a whole
   */
  public boolean isPackageFile(@NonNull String fileNameWithPath) {
    for (String folder : new String[]{getPupPackRootDirectory(), getDMDPath(), getAltSoundFolder()}) {
      if (folder != null && isFileBelowFolder(folder, fileNameWithPath)) {
        return true;
      }
    }
    return false;
  }

  /**
   * @return true if the archive has a .cfg file of PinMAME, the ones of a PUP pack, DMD bundle, ... don't count
   */
  private boolean hasMameCfgFile() {
    return getFilteredFilenamesWithPath().stream()
        .anyMatch(name -> CFG_SUFFIX.equalsIgnoreCase(FilenameUtils.getExtension(name)) && !isPackageFile(name));
  }

  /**
   * The files next to the table file that are uploaded as table files.
   */
  private static final Set<AssetType> TABLE_COMPANION_TYPES = EnumSet.of(AssetType.INI, AssetType.VBS, AssetType.POV, AssetType.RES,
      AssetType.NIX, AssetType.SCV, AssetType.DIRECTB2S);

  /**
   * VPX reads the ini and the script override of a table named after the table file, otherwise named after its folder
   * ({@code PinTable::GetCompanionFileName}). Only that one is installed as the ini / script of the table, the VR ini
   * ({@code .vr.ini}, {@code .vr-<profile>.ini}) too. If an ini has none of these names (e.g. "Table.ini" for "Table v1.1.vpx"), the first one is
   * taken as before; a script with another name is never the script of the table (it is a helper script).
   *
   * @param fileNames the files next to the table file
   */
  static List<String> selectCompanionFiles(List<String> fileNames, AssetType assetType, String tableFileWithPath) {
    String suffix = "." + (AssetType.INI.equals(assetType) ? "ini" : "vbs");
    String tableName = FilenameUtils.getBaseName(fileNameOf(tableFileWithPath)) + suffix;
    String parent = StringUtils.removeEnd(getParentPath(tableFileWithPath), "/");
    String folderName = parent.isEmpty() ? null : fileNameOf(parent) + suffix;

    List<String> result = new ArrayList<>();
    List<String> others = new ArrayList<>();
    for (String fileName : fileNames) {
      if (fileName.toLowerCase().matches(".*\\.vr(-[a-z0-9-]+)?\\.ini")) {
        result.add(fileName);
      }
      else {
        others.add(fileName);
      }
    }
    String selected = others.stream().filter(tableName::equalsIgnoreCase).findFirst()
        .orElse(folderName != null ? others.stream().filter(folderName::equalsIgnoreCase).findFirst().orElse(null) : null);
    if (selected == null && AssetType.INI.equals(assetType) && !others.isEmpty()) {
      selected = others.getFirst();
    }
    if (selected != null) {
      result.addFirst(selected);
    }
    return result;
  }

  private static String fileNameOf(String fileNameWithPath) {
    int index = fileNameWithPath.lastIndexOf('/');
    return index >= 0 ? fileNameWithPath.substring(index + 1) : fileNameWithPath;
  }

  public List<String> getFileNamesForExtension(String extension) {
    List<String> result = new ArrayList<>();
    for (String file : getFilteredFilenamesWithPath()) {
      String fileName = getFileName(file);
      if (fileName.toLowerCase().endsWith("." + extension.toLowerCase())) {
        result.add(fileName);
      }
    }
    return result;
  }

  public String getFileNameWithPathForExtension(String extension) {
    for (String file : getFilteredFilenamesWithPath()) {
      if (file.toLowerCase().endsWith("." + extension.toLowerCase())) {
        return file;
      }
    }
    return null;
  }

  public String validateAssetTypeInArchive(AssetType assetType) {
    return switch (assetType) {
      case VPX -> {
        if (hasFileWithSuffix("vpx")) {
          yield null;
        }
        yield "This archive does not not contain a .vpx file.";
      }
      case VPT -> {
        if (hasFileWithSuffix("vpt")) {
          yield null;
        }
        yield "This archive does not not contain a .vpt file.";
      }
      case FPT -> {
        if (hasFileWithSuffix("fpt")) {
          yield null;
        }
        yield "This archive does not not contain a .fpt file.";
      }
      case DIRECTB2S -> {
        if (isBackglass()) {
          yield null;
        }
        yield "This archive does not not contain a .directb2s or .B2SPro file.";
      }
      case RES -> {
        if (hasFileWithSuffix("res")) {
          yield null;
        }
        yield "This archive does not not contain a .res file.";
      }
      case ROM -> {
        if ((isRom() || hasFileWithSuffixAndNot("zip", "pup", "pov")) && !isFpTable()) {
          yield null;
        }
        yield "This archive does not not contain a ROM file.";
      }
      case DMD_PACK -> {
        if (isDMD()) {
          yield null;
        }
        yield "This archive does not not contain a DMD bundle.";
      }
      case FP_MODEL_PACK -> {
        if (!getFpModelPacks().isEmpty()) {
          yield null;
        }
        yield "This archive does not not contain a Future Pinball Model bundle.";
      }
      case DIF -> {
        if (hasFileWithSuffix("dif")) {
          yield null;
        }
        yield "This archive does not not contain a .dif file.";
      }
      case ALT_SOUND -> {
        if (isAltSound()) {
          yield null;
        }
        yield "This archive is not a valid ALT sound package.";
      }
      case NV -> {
        if (hasFileWithSuffix(NVRAM_SUFFIX)) {
          yield null;
        }
        yield "This archive does not have a .nv file.";
      }
      case FPL -> {
        if (hasFileWithSuffix(FPL_SUFFIX)) {
          yield null;
        }
        yield "This archive does not have a .fpl file.";
      }
      case CFG -> {
        if (hasFileWithSuffix(CFG_SUFFIX)) {
          yield null;
        }
        yield "This archive does not have a .cfg file.";
      }
      case BAM_CFG -> {
        if (hasFileWithSuffix(BAM_CFG_SUFFIX)) {
          yield null;
        }
        yield "This archive does not have a BAM .cfg file.";
      }
      case ALT_COLOR, PAC, VNI, CRZ, CROMC, PAL -> {
        if (isAltColor()) {
          yield null;
        }
        yield "This archive is not a valid ALT color package.";
      }
      case MUSIC, MUSIC_BUNDLE -> {
        if (isMusic()) {
          yield null;
        }
        yield "This archive is not a valid music files.";
      }
      case PUP_PACK -> {
        if (isPUPPack()) {
          yield null;
        }
        yield "This archive is not a valid PUP pack.";
      }
      case FRONTEND_MEDIA -> {
        if (isMediaPack()) {
          yield null;
        }
        yield "This archive is not a valid media pack.";
      }
      case POV -> {
        if (hasFileWithSuffix("pov")) {
          yield null;
        }
        yield "This archive does not not contain a .pov file.";
      }
      case VBS -> {
        if (!getFileNamesForAssetType(AssetType.VBS).isEmpty()) {
          yield null;
        }
        yield "This archive does not not contain a .vbs file.";
      }
      case NIX -> {
        if (hasFileWithSuffix("nix")) {
          yield null;
        }
        yield "This archive does not not contain a .nix file.";
      }
      case SCV -> {
        if (hasFileWithSuffix("scv")) {
          yield null;
        }
        yield "This archive does not not contain a .scv file.";
      }
      case INI -> {
        // next to a table file only its own ini counts, not e.g. user/VPReg.ini
        if (!getFileNamesForAssetType(AssetType.INI).isEmpty() && (getTableFileWithPath() != null || hasFileWithSuffixAndNot("ini", "pinup"))) {
          yield null;
        }
        yield "This archive does not not contain a .ini file.";
      }
      default -> {
        LOG.error("Unmapped asset type: {}", assetType + "/" + assetType.name());
        throw new UnsupportedOperationException("Unmapped asset type: " + assetType + "/" + assetType.name());
      }
    };
  }

  public List<AssetType> getAssetTypes() {
    Set<AssetType> result = new LinkedHashSet<>();
    if (hasFileWithSuffix("vpx")) {
      result.add(AssetType.VPX);
    }

    if (hasFileWithSuffix("vpt")) {
      result.add(AssetType.VPX);
    }

    if (hasFileWithSuffix("fpt")) {
      result.add(AssetType.FPT);
    }

    if (hasFileWithSuffix("fpt") && hasFileWithSuffix("cfg")) {
      result.add(AssetType.BAM_CFG);
    }

    if (hasFileWithSuffix("fpl")) {
      result.add(AssetType.FPL);
    }

    if (hasFileWithSuffix("vpx") && hasFileWithSuffix("cfg")) {
      result.add(AssetType.CFG);
    }

    if (hasFileWithSuffix("dif")) {
      result.add(AssetType.DIF);
    }

    if (hasFileWithSuffix("cRZ")) {
      result.add(AssetType.CRZ);
    }

    if (hasFileWithSuffix("cROMc")) {
      result.add(AssetType.CROMC);
    }

    if (isBackglass()) {
      result.add(AssetType.DIRECTB2S);
    }

    if (hasFileWithSuffix("res")) {
      result.add(AssetType.RES);
    }

    if (isAltSound()) {
      result.add(AssetType.ALT_SOUND);
    }

    if (isPUPPack()) {
      result.add(AssetType.PUP_PACK);
    }

    if (isDMD()) {
      result.add(AssetType.DMD_PACK);
    }

    if (isMusic()) {
      result.add(AssetType.MUSIC);
    }

    if (isAltColor()) {
      result.add(getAltColor());
    }

    if (isRom()) {
      result.add(AssetType.ROM);
    }

    if (isMediaPack()) {
      result.add(AssetType.FRONTEND_MEDIA);
    }

    if (hasFileWithSuffix("pov")) {
      result.add(AssetType.POV);
    }

    if (hasFileWithSuffix(NVRAM_SUFFIX)) {
      result.add(AssetType.NV);
    }

    if (hasMameCfgFile()) {
      result.add(AssetType.CFG);
    }

    if (!getFileNamesForAssetType(AssetType.INI).isEmpty()) {
      result.add(AssetType.INI);
    }

    if (!getFileNamesForAssetType(AssetType.VBS).isEmpty()) {
      result.add(AssetType.VBS);
    }

    if (hasFileWithSuffix("nix")) {
      result.add(AssetType.NIX);
    }

    if (hasFileWithSuffix("scv")) {
      result.add(AssetType.SCV);
    }
    return new ArrayList<>(result);
  }

  private boolean isPUPPack() {
    return getPupPackRootDirectory() != null;
  }

  private boolean isMediaPack() {
    VPinScreen[] values = VPinScreen.values();
    for (VPinScreen value : values) {
      List<String> popperMediaFiles = getPopperMediaFiles(value);
      if (!popperMediaFiles.isEmpty()) {
        return true;
      }
    }
    return false;
  }

  private AssetType getAltColor() {
    for (String file : getFilteredFilenamesWithPath()) {
      String suffix = FilenameUtils.getExtension(file);
      if (altColorSuffixes.contains(suffix.toLowerCase())) {
        return AssetType.fromExtension(null, suffix);
      }
    }
    return null;
  }

  /**
   * @return the files of the folder of the table file in the archive with their path, the table folder of an archive in
   * the VPX 10.8.1 layout; empty if there is no table file
   */
  public List<String> getTableFolderFiles() {
    String tableFile = getTableFileWithPath();
    if (tableFile == null) {
      return Collections.emptyList();
    }
    String parent = getParentPath(tableFile).toLowerCase();
    List<String> result = new ArrayList<>();
    for (String fileName : getFilteredFilenamesWithPath()) {
      if (fileName.toLowerCase().startsWith(parent) && !fileName.endsWith("/")) {
        result.add(fileName);
      }
    }
    return result;
  }

  /**
   * @return the path of the folder of the table file in the archive, with a trailing '/', empty for the archive root,
   * null if there is no table file
   */
  public String getTableFolderPath() {
    String tableFile = getTableFileWithPath();
    return tableFile != null ? getParentPath(tableFile) : null;
  }

  /**
   * @return true if the archive holds a table in the VPX 10.8.1 file layout (also used by VPX 10.9), see
   * VPX-10.8.1-FileLayout.md: the table file and a "pinmame" folder in the same folder. Tables without a ROM have none,
   * they are recognized by the information file, the medias, serum or vni folder next to the table file or, if the table
   * has its own folder, by the user or scripts folder. That is not enough if there are folders of the classic layout
   * (VPinMAME, Tables, ...) next to it.
   */
  public boolean isPerTableLayout() {
    if (hasPinmameFolder()) {
      return true;
    }
    Set<String> folders = getFoldersNextToTable();
    if (folders.stream().anyMatch(CLASSIC_LAYOUT_MARKERS::contains)) {
      return false;
    }
    return getTableInfoFileWithPath() != null
        || !getTableMediasFiles().isEmpty()
        || folders.contains("serum") || folders.contains("vni")
        || (getTableFolderName() != null && (folders.contains("user") || folders.contains("scripts")));
  }

  /**
   * @return the ids of the VPX 10.9 plugins the files of the archive need, excluded files are left out
   */
  public List<String> getRequiredVpxPlugins() {
    List<String> plugins = new ArrayList<>();
    if (validateAssetTypeInArchive(AssetType.ROM) == null) {
      plugins.add("PinMAME");
    }
    if (validateAssetTypeInArchive(AssetType.DIRECTB2S) == null) {
      // the B2S plugin does not load .B2SPro files
      boolean pro = hasFileWithSuffix("b2spro");
      if (!pro || hasFileWithSuffix("directb2s")) {
        plugins.add("B2S");
      }
      if (pro) {
        plugins.add("B2SPro");
      }
    }
    if (validateAssetTypeInArchive(AssetType.PUP_PACK) == null) {
      plugins.add("PUP");
    }
    if (hasFileWithSuffix("crz") || hasFileWithSuffix("cromc")) {
      plugins.add("Serum");
    }
    if (hasFileWithSuffix("vni") || hasFileWithSuffix("pal")) {
      plugins.add("VNI");
    }
    if (validateAssetTypeInArchive(AssetType.ALT_SOUND) == null) {
      plugins.add("AltSound");
    }
    if (validateAssetTypeInArchive(AssetType.DMD_PACK) == null) {
      plugins.add("FlexDMD");
    }
    return plugins;
  }

  /**
   * @return true if there is a "pinmame" folder next to the table file
   */
  public boolean hasPinmameFolder() {
    return getFoldersNextToTable().contains(PINMAME_FOLDER);
  }

  /**
   * @return the folders next to the table file, lower case
   */
  private Set<String> getFoldersNextToTable() {
    String tableFile = getTableFileWithPath();
    if (tableFile == null) {
      return Collections.emptySet();
    }
    String parent = getParentPath(tableFile).toLowerCase();
    Set<String> result = new HashSet<>();
    for (String fileName : fileNamesWithPath) {
      String lower = fileName.toLowerCase();
      int end = lower.startsWith(parent) ? lower.indexOf('/', parent.length()) : -1;
      if (end > 0) {
        result.add(lower.substring(parent.length(), end));
      }
    }
    return result;
  }

  /**
   * Folders next to a table file that show that the archive has the classic layout of an installation, lower case.
   */
  private static final Set<String> CLASSIC_LAYOUT_MARKERS = Set.of("vpinmame", "tables", "visual pinball", "visualpinball",
      "pinupsystem", "pupsystem", "b2sserver", "dmdext");

  /**
   * @return the name of the folder that contains the table file in the archive, e.g. "Twister (Sega 1996)", or null if
   * the table file is on the root level of the archive
   */
  @Nullable
  public String getTableFolderName() {
    String tableFile = getTableFileWithPath();
    if (tableFile == null) {
      return null;
    }
    String parent = StringUtils.removeEnd(getParentPath(tableFile), "/");
    return StringUtils.isEmpty(parent) ? null : getFileName(parent);
  }

  /**
   * @return the path of the "&lt;table folder&gt;.info" or "&lt;table name&gt;.info" file of the VPX 10.8.1 layout
   * next to the table file, or null if there is none
   */
  @Nullable
  public String getTableInfoFileWithPath() {
    String tableFile = getTableFileWithPath();
    if (tableFile == null) {
      return null;
    }
    String parent = getParentPath(tableFile);
    List<String> candidates = new ArrayList<>();
    candidates.add(parent + FilenameUtils.getBaseName(tableFile) + ".info");
    String folderName = getTableFolderName();
    if (folderName != null) {
      candidates.add(parent + folderName + ".info");
    }
    for (String candidate : candidates) {
      for (String fileName : getFilteredFilenamesWithPath()) {
        if (fileName.equalsIgnoreCase(candidate)) {
          return fileName;
        }
      }
    }
    return null;
  }

  @Nullable
  private String getTableFileWithPath() {
    for (String suffix : new String[]{"vpx", "vpt"}) {
      String tableFile = getFileNameWithPathForExtension(suffix);
      if (tableFile != null) {
        return tableFile;
      }
    }
    return null;
  }

  /**
   * @return the folder of the given archive entry including the trailing slash, an empty string for root entries
   */
  private static String getParentPath(String fileNameWithPath) {
    int index = fileNameWithPath.lastIndexOf('/');
    return index >= 0 ? fileNameWithPath.substring(0, index + 1) : "";
  }

  private static boolean isPerTableRomFile(String fileNameWithPath) {
    String lower = fileNameWithPath.toLowerCase();
    return lower.startsWith(PINMAME_FOLDER + "/roms/") || lower.contains("/" + PINMAME_FOLDER + "/roms/");
  }

  private static boolean isPerTableSamplesFile(String fileNameWithPath) {
    String lower = fileNameWithPath.toLowerCase();
    return lower.startsWith(PINMAME_FOLDER + "/samples/") || lower.contains("/" + PINMAME_FOLDER + "/samples/");
  }

  /**
   * @return true for a zip that belongs to the ALT sound package of the archive, e.g. a copy of its "g-sound.csv". It is
   * installed with the package and is no ROM.
   */
  private boolean isAltSoundZip(@NonNull String fileNameWithPath) {
    if (!fileNameWithPath.toLowerCase().endsWith(".zip") || isPerTableRomFile(fileNameWithPath)) {
      return false;
    }
    String name = getFileName(fileNameWithPath);
    if (name.equalsIgnoreCase("g-sound.zip") || name.equalsIgnoreCase("altsound.zip")) {
      return true;
    }
    String altSoundFolder = getAltSoundFolder();
    if (altSoundFolder == null || !isFileBelowFolder(altSoundFolder, fileNameWithPath)) {
      return false;
    }
    // a bundle with all files in one folder: the zip next to the table can be its ROM
    String tableFile = getTableFileWithPath();
    return tableFile == null || !isFileBelowFolder(altSoundFolder, tableFile);
  }

  public boolean isVpxOrFpTable() {
    String ext = FilenameUtils.getExtension(this.file.getName()).toLowerCase();
    if (ext.equalsIgnoreCase(AssetType.VPX.name())
        || ext.equalsIgnoreCase(AssetType.VPT.name())
        || ext.equalsIgnoreCase(AssetType.FPT.name())) {
      return true;
    }

    return validateAssetTypeInArchive(AssetType.VPX) == null
        || validateAssetTypeInArchive(AssetType.VPT) == null
        || validateAssetTypeInArchive(AssetType.FPT) == null;
  }

  public boolean isVpxTable() {
    String ext = FilenameUtils.getExtension(this.file.getName()).toLowerCase();
    if (ext.equalsIgnoreCase(AssetType.VPX.name()) || ext.equalsIgnoreCase(AssetType.VPT.name())) {
      return true;
    }

    return validateAssetTypeInArchive(AssetType.VPX) == null || validateAssetTypeInArchive(AssetType.VPT) == null;
  }

  public boolean isFpTable() {
    String ext = FilenameUtils.getExtension(this.file.getName()).toLowerCase();
    if (ext.equalsIgnoreCase(AssetType.FPT.name())) {
      return true;
    }

    return validateAssetTypeInArchive(AssetType.FPT) == null;
  }

  public boolean isPatch() {
    String ext = FilenameUtils.getExtension(this.file.getName()).toLowerCase();
    if (ext.equalsIgnoreCase(AssetType.DIF.name())) {
      return true;
    }
    return validateAssetTypeInArchive(AssetType.DIF) == null;
  }

  @Nullable
  public EmulatorType getEmulatorType() {
    String ext = FilenameUtils.getExtension(this.file.getName()).toLowerCase();
    if (validateAssetTypeInArchive(AssetType.FPT) == null || ext.equalsIgnoreCase(AssetType.FPT.name())) {
      return EmulatorType.FuturePinball;
    }
    if (validateAssetTypeInArchive(AssetType.VPT) == null || ext.equalsIgnoreCase(AssetType.VPT.name())) {
      return EmulatorType.VisualPinball;
    }
    if (validateAssetTypeInArchive(AssetType.VPX) == null || ext.equalsIgnoreCase(AssetType.VPX.name())) {
      return EmulatorType.VisualPinball;
    }
    return null;
  }

  private boolean isAltSound() {
    for (String name : getFilteredFilenamesWithPath()) {
      if (name.contains("altsound.csv") || name.contains("g-sound.csv")) {
        return true;
      }
    }
    return false;
  }

  private boolean isAltColor() {
    for (String name : getFilteredFilenamesWithPath()) {
      String suffix = FilenameUtils.getExtension(name).toLowerCase();
      if (altColorSuffixes.contains(suffix)) {
        return true;
      }
    }
    return false;
  }

  private List<String> getFpModelPacks() {
    List<String> result = new ArrayList<>();
    for (String fileName : getFilteredFilenamesWithPath()) {
      String suffix = FilenameUtils.getExtension(fileName);
      String name = FilenameUtils.getBaseName(fileName);
      if (AssetType.FPT.name().equalsIgnoreCase(suffix)) {
        String modelFile = name + ".zip";
        for (String s : getFilteredFilenamesWithPath()) {
          if (s.endsWith(modelFile)) {
            result.add(s);
            break;
          }
        }
      }
    }
    return result;
  }

  /**
   * Audio files of an ALT sound package are no music. When the package has its own folder, e.g. altsound/&lt;rom&gt; of
   * the VPX 10.8.1 layout, the audio files outside of it can still be music.
   */
  public boolean isMusic() {
    if (isAltSound() && getAltSoundFolder() == null) {
      return false;
    }
    return getMusicFolder() != null;
  }

  public boolean isDMD() {
    return getDMDPath() != null;
  }


  public String getRelativeMusicPath() {
    String pupPackRootDirectory = getPupPackRootDirectory();
    String dmdDirectory = getDMDPath();
    String altSoundFolder = getAltSoundFolder();

    for (String filenameWithPath : getFilteredFilenamesWithPath()) {
      //ignore pup pack audio files
      if (pupPackRootDirectory != null && isFileBelowFolder(pupPackRootDirectory, filenameWithPath)) {
        continue;
      }
      //ignore ALT sound audio files
      if (altSoundFolder != null && isFileBelowFolder(altSoundFolder, filenameWithPath)) {
        continue;
      }
      //ignore DMD audio files
      if (dmdDirectory != null && isFileBelowFolder(dmdDirectory, filenameWithPath)) {
        continue;
      }
      //ignore frontend audio files
      if (VpxMediaFiles.isMediasFolderEntry(filenameWithPath)) {
        continue;
      }

      //analyze audio files only
      String suffix = FilenameUtils.getExtension(filenameWithPath);
      if (suffix.equalsIgnoreCase("ogg") || suffix.equalsIgnoreCase("mp3") || suffix.equalsIgnoreCase("wav")) {
        //strip the actual file name first
        if (filenameWithPath.contains("/")) {
          filenameWithPath = filenameWithPath.substring(0, filenameWithPath.lastIndexOf("/") + 1);
        }

//        if (filenameWithPath.toLowerCase().contains("music/")) {
//          filenameWithPath = filenameWithPath.substring(filenameWithPath.indexOf("/") + 1);
//        }

        return filenameWithPath;
      }
    }
    return null;
  }

  @Nullable
  public String getRelativeMusicPathWithoutMusicFolder() {
    String filenameWithPath = getRelativeMusicPath();
    String musicRoot = getMusicRootFolder(filenameWithPath);
    return musicRoot != null ? filenameWithPath.substring(musicRoot.length()) : filenameWithPath;
  }

  /**
   * @param relativePath the folder of the music files in the archive, e.g. "Primus 1.1/Music/primus/"
   * @return the part of the path up to and including the "Music/" folder, e.g. "Primus 1.1/Music/", which is not part of the
   * installed path; null if there is no such folder
   */
  @Nullable
  public static String getMusicRootFolder(@Nullable String relativePath) {
    if (relativePath == null) {
      return null;
    }
    String path = "/" + relativePath.toLowerCase();
    int index = path.indexOf("/music/");
    return index >= 0 ? relativePath.substring(0, index + "music/".length()) : null;
  }

  public String getDMDPath() {
    String pupPackRoot = getPupPackRootDirectory();
    for (String filenameWithPath : getFilteredFolders()) {
      if (pupPackRoot != null && isFileBelowFolder(pupPackRoot, filenameWithPath)) {
        continue;
      }

      String[] split = filenameWithPath.split("/");
      for (String segment : split) {
        if (isUltraOrFlexDmdFolder(segment)) {
          return filenameWithPath.substring(0, filenameWithPath.indexOf(segment) + segment.length());
        }

        if (isDmdFolder(segment)) {
          return filenameWithPath;
        }
      }
    }
    return null;
  }

  /**
   * @return {@link #getDMDPath()} without the folders the archive has been packed with, e.g. "TableDMD" for
   * "Table v1.0/TableDMD": the path of the DMD folder next to the table
   */
  @Nullable
  public String getDMDInstallPath() {
    String path = getDMDPath();
    if (path == null) {
      return null;
    }
    String[] segments = path.split("/");
    for (int i = 0; i < segments.length; i++) {
      if (isUltraOrFlexDmdFolder(segments[i]) || isDmdFolder(segments[i])) {
        return String.join("/", Arrays.copyOfRange(segments, i, segments.length));
      }
    }
    return path;
  }

  private static boolean isUltraOrFlexDmdFolder(String name) {
    return name.contains("UltraDMD") || name.contains("FlexDMD");
  }

  private static boolean isDmdFolder(String name) {
    return (name.endsWith("DMD") || name.toLowerCase().endsWith(".flex"))
        && !name.equalsIgnoreCase("DMD")
        && !name.equalsIgnoreCase("FullDMD")
        && !name.contains(" ");
  }

  public boolean isBackglass() {
    for (String extension : BackglassFileType.extensions()) {
      if (hasFileWithSuffix(extension)) {
        return true;
      }
    }
    return false;
  }

  public boolean isRes() {
    return hasFileWithSuffix("res");
  }

  private boolean hasFileWithSuffix(String s) {
    for (String fileName : getFilteredFilenamesWithPath()) {
      String suffix = FilenameUtils.getExtension(fileName);
      if (suffix.equalsIgnoreCase(s) && !fileName.toLowerCase().endsWith("altsound.ini")) {
        return true;
      }
    }
    return false;
  }

  private boolean hasFileWithSuffixAndNot(String s, String... exlusions) {
    for (String file : getFilteredFilenamesWithPath()) {
      String fileName = getFileName(file);
      String suffix = FilenameUtils.getExtension(fileName);
      if (suffix.equalsIgnoreCase(s) && !isPerTableSamplesFile(file) && !isAltSoundZip(file)) {
        for (String exlusion : exlusions) {
          if (fileName.toLowerCase().contains(exlusion.toLowerCase())) {
            return false;
          }
        }
        return true;
      }
    }
    return false;
  }

  private boolean isRom() {
    if (isFpTable()) {
      return false;
    }

    if (getFilteredFolders().isEmpty()) {
      for (String fileName : getFilteredFilenamesWithPath()) {
        String suffix = FilenameUtils.getExtension(fileName);
        if (romSuffixes.contains(suffix.toLowerCase())) {
          return true;
        }
        if (suffix.length() == 2) {
          try {
            String s = suffix.substring(suffix.length() - 1);
            Integer.parseInt(s);
            return true;
          }
          catch (Exception e) {
            //ignore
          }
        }
      }

      //some rom names only contains files with numeric endings.
      for (String fileName : getFilteredFilenamesWithPath()) {
        String suffix = FilenameUtils.getExtension(fileName);
        try {
          Integer.parseInt(suffix);
          return true;
        }
        catch (Exception e) {
          //
        }
      }
    }
    else {
      for (String fileNameWithPath : getFilteredFilenamesWithPath()) {
        if (fileNameWithPath.toLowerCase().contains("rom") && fileNameWithPath.endsWith(".zip") && !isPerTableSamplesFile(fileNameWithPath)
            && !isAltSoundZip(fileNameWithPath)) {
          return true;
        }
      }
    }

    return false;
  }

  //a folder is very likely a pup pack root if it directly contains at least this many
  //subfolders, and those subfolders together hold at least this many video files
  private final static int PUP_PACK_MIN_SUBFOLDERS = 10;
  private final static int PUP_PACK_MIN_VIDEOS = 10;

  public String getPupPackRootDirectory() {
    String match = null;
    for (String name : getFilteredFilenamesWithPath()) {
      if (name.contains("screens.pup")
          || (name.toLowerCase().contains("option") && name.toLowerCase().endsWith(".bat"))
          || name.contains("EditThisPuPPack.bat")
          || (name.toLowerCase().contains("screen") && name.toLowerCase().endsWith(".bat"))
          || name.contains("scriptonly.txt")) {
        if (name.contains("/")) {
          String path = name.substring(0, name.lastIndexOf("/") + 1);

          //always use shortest path to exclude the options folders
          if (match == null || match.length() > path.length()) {
            match = path;
          }
        }
      }
    }

    //white space check for pup pack names
    if (match != null) {
      String parentFolder = match.substring(0, match.length() - 1);
      if (parentFolder.contains("/")) {
        parentFolder = parentFolder.substring(parentFolder.lastIndexOf("/") + 1);
      }
      if (parentFolder.contains(" ")) {
        match = null;
      }
    }

    if (match == null) {
      match = findPupPackRootDirectoryByVideoFolderStructure();
    }

    return match;
  }

  /**
   * Fallback for pup packs that ship without any of the usual marker files:
   * finds a folder that directly contains a large number of subfolders that
   * together hold a large number of video files, which is the typical shape
   * of a pup pack's screen folders (e.g. "topper", "fulldmd", "videointro", ...).
   */
  private String findPupPackRootDirectoryByVideoFolderStructure() {
    Map<String, Set<String>> subFoldersByParent = new HashMap<>();
    for (String folder : getFilteredFolders()) {
      int lastSlash = folder.lastIndexOf("/");
      if (lastSlash < 0) {
        continue;
      }
      String parent = folder.substring(0, lastSlash);
      String subFolder = folder.substring(lastSlash + 1);
      subFoldersByParent.computeIfAbsent(parent, k -> new HashSet<>()).add(subFolder);
    }

    String bestMatch = null;
    int bestSubFolderCount = PUP_PACK_MIN_SUBFOLDERS - 1;
    for (Map.Entry<String, Set<String>> entry : subFoldersByParent.entrySet()) {
      int subFolderCount = entry.getValue().size();
      if (subFolderCount <= bestSubFolderCount) {
        continue;
      }

      String parentPath = entry.getKey() + "/";
      long videoCount = getFilteredFilenamesWithPath().stream()
          .filter(name -> isFileBelowFolder(parentPath, name))
          .filter(name -> videoSuffixes.contains(FilenameUtils.getExtension(name).toLowerCase()))
          .count();

      if (videoCount >= PUP_PACK_MIN_VIDEOS) {
        bestMatch = parentPath;
        bestSubFolderCount = subFolderCount;
      }
    }

    return bestMatch;
  }

  public byte[] readFile(String name) {
    return PackageUtil.readFile(file, name);
  }

  private boolean isReadMe(String fileName) {
    if (fileName.toLowerCase().endsWith(".txt")) {
      if (fileName.toLowerCase().contains("readme") || fileName.toLowerCase().contains("read me")) {
        return true;
      }

      return !fileName.contains("/");
    }
    return false;
  }

  private static boolean isPopperMediaFile(VPinScreen screen, String pupPackRootDirectory, String fileNameWithPath) {
    if (fileNameWithPath.toLowerCase().contains("screenshot")) {
      return false;
    }

    // the backglass frames of the .res file (backups), not frontend media
    if (fileNameWithPath.toLowerCase().startsWith("_frames/") || fileNameWithPath.toLowerCase().contains("/_frames/")) {
      return false;
    }

    if (!screen.equals(VPinScreen.Menu) && !screen.equals(VPinScreen.DMD) && fileNameWithPath.contains("DMD/")) {
      return false;
    }

    if (pupPackRootDirectory != null && isFileBelowFolder(pupPackRootDirectory, fileNameWithPath)) {
      return false;
    }

    // "medias/(Type) name.ext" of the VPX 10.8.1 layout: only the type counts, the name is the one of the table
    if (VpxMediaFiles.isMediasFolderEntry(fileNameWithPath)) {
      VpxMediaFiles.MediaFile media = VpxMediaFiles.parse(FilenameUtils.getName(fileNameWithPath));
      return media != null && media.screen().equals(screen);
    }

    String suffix = FilenameUtils.getExtension(fileNameWithPath);
    if (!mediaSuffixes.contains(suffix.toLowerCase())) {
      return false;
    }

    if (screen.equals(VPinScreen.AudioLaunch) && (fileNameWithPath.toLowerCase().contains("launch"))) {
      return true;
    }

    if (screen.equals(VPinScreen.Audio) && (fileNameWithPath.toLowerCase().contains("launch"))) {
      return false;
    }

    if (screen.equals(VPinScreen.GameHelp) && (fileNameWithPath.toLowerCase().contains("help") || fileNameWithPath.toLowerCase().contains("rule") || fileNameWithPath.toLowerCase().contains("card"))) {
      return true;
    }

    if (screen.equals(VPinScreen.GameInfo) && fileNameWithPath.toLowerCase().contains("flyer")) {
      return true;
    }

    if (screen.equals(VPinScreen.Menu) && (fileNameWithPath.toLowerCase().contains("fulldmd") || fileNameWithPath.toLowerCase().contains("apron"))) {
      return true;
    }


    if (!fileNameWithPath.toLowerCase().contains(screen.name().toLowerCase())) {
      return false;
    }

    //ignore DMD files from DMD bundles
    if (screen.equals(VPinScreen.DMD)) {
      if (fileNameWithPath.indexOf("/") > fileNameWithPath.toLowerCase().indexOf(screen.name().toLowerCase())) {
        return false;
      }
      return !fileNameWithPath.contains("UltraDMD");
    }

    return true;
  }

}
