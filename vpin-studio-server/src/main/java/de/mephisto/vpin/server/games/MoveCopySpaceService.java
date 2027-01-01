package de.mephisto.vpin.server.games;

import de.mephisto.vpin.restclient.frontend.FrontendMedia;
import de.mephisto.vpin.restclient.frontend.FrontendMediaItem;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheck;
import de.mephisto.vpin.restclient.games.descriptors.MoveCopyCheckDescriptor;
import de.mephisto.vpin.restclient.util.OSUtil;
import de.mephisto.vpin.server.altcolor.AltColorService;
import de.mephisto.vpin.server.altsound.AltSoundService;
import de.mephisto.vpin.server.dmd.DMDService;
import de.mephisto.vpin.server.frontend.FrontendService;
import de.mephisto.vpin.server.music.MusicService;
import de.mephisto.vpin.server.puppack.PupPack;
import de.mephisto.vpin.server.puppack.PupPacksService;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpmu.RomFileCopy;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import org.apache.commons.io.FileUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.FileStore;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Estimates the disk space the move or copy of tables needs, see {@link MoveCopyCheck#getMissingSpace()}.
 */
@Service
public class MoveCopySpaceService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  /**
   * Must be left for Windows, VPX (cache, logs) and the small files that are not part of the estimation.
   */
  static final long RESERVED_BYTES = 256L * 1024 * 1024;

  @Autowired
  private FrontendService frontendService;

  @Autowired
  private PupPacksService pupPacksService;

  @Autowired
  private AltSoundService altSoundService;

  @Autowired
  private AltColorService altColorService;

  @Autowired
  private DMDService dmdService;

  @Autowired
  private MusicService musicService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private FolderLookupService folderLookupService;

  /**
   * The space used on a drive while the tables are processed one after the other: a move releases the space of each table
   * before the next one is copied.
   */
  static final class Usage {
    private long current;
    private long peak;

    void add(long bytes) {
      current += bytes;
      peak = Math.max(peak, current);
    }

    void release(long bytes) {
      current -= bytes;
    }

    long getPeak() {
      return peak;
    }
  }

  private static final class Drive {
    private final String name;
    private final FileStore store;
    private final Usage usage = new Usage();

    private Drive(@NonNull String name, @NonNull FileStore store) {
      this.name = name;
      this.store = store;
    }
  }

  /**
   * @param targetMediaFolder the folder the frontend media is copied to, null if it is not copied
   * @return the drives that do not have enough free space for the tables
   */
  @NonNull
  public List<MoveCopyCheck.MissingSpace> getMissingSpace(@NonNull List<Game> games, @NonNull GameEmulator target, @Nullable File targetMediaFolder,
                                                          @NonNull MoveCopyCheckDescriptor options) {
    List<MoveCopyCheck.MissingSpace> result = new ArrayList<>();
    if (target.getGamesFolder() == null) {
      return result;
    }
    Map<FileStore, Drive> drives = new LinkedHashMap<>();
    try {
      for (Game game : games) {
        addGame(drives, game, target, targetMediaFolder, options);
      }
      for (Drive drive : drives.values()) {
        long free = drive.store.getUsableSpace();
        LOG.info("The tables need {} bytes on {}, {} bytes are free", drive.usage.getPeak(), drive.name, free);
        if (drive.usage.getPeak() > 0 && drive.usage.getPeak() + RESERVED_BYTES > free) {
          result.add(new MoveCopyCheck.MissingSpace(drive.name, drive.usage.getPeak(), free));
        }
      }
    }
    catch (Exception e) {
      //the check must not prevent the operation
      LOG.warn("Failed to check the free disk space: {}", e.getMessage(), e);
    }
    return result;
  }

  private void addGame(@NonNull Map<FileStore, Drive> drives, @NonNull Game game, @NonNull GameEmulator target, @Nullable File targetMediaFolder,
                       @NonNull MoveCopyCheckDescriptor options) throws IOException {
    boolean perTableSource = folderLookupService.isPerTableFileStructure(game);
    boolean perTableTarget = target.isPerTableFileStructureSupported();
    long tableFiles = getTableFilesSize(game);
    long mediaFiles = getMediaSize(game);

    Usage tables = getDrive(drives, target.getGamesFolder()).usage;
    // the link keeps its space if the source is deleted
    long linkedRom = 0;
    if (perTableSource) {
      boolean skipped = perTableTarget && options.isSkipVPinMAMEFiles();
      linkedRom = skipped ? 0 : getLinkedRomSize(game, target);
      long folder = getSize(game.getGameFolder()) - linkedRom;
      tables.add(skipped ? folder - getSize(new File(game.getGameFolder(), FolderLookupService.PINMAME_FOLDER)) : folder);
    }
    else {
      tables.add(tableFiles + getAssetsSize(game, target, perTableTarget && options.isSkipVPinMAMEFiles()));
    }
    if (perTableTarget && options.isExportMediasFolder()) {
      tables.add(mediaFiles);
    }
    if (targetMediaFolder != null) {
      getDrive(drives, targetMediaFolder).usage.add(mediaFiles);
    }

    //the ROM, PUP pack, ... of the shared folders are kept
    if (options.isMove()) {
      boolean folderDeleted = perTableSource && !(perTableTarget && options.isSkipVPinMAMEFiles());
      getDrive(drives, game.getGameFolder()).usage.release(folderDeleted ? getSize(game.getGameFolder()) - linkedRom : tableFiles);
    }
  }

  /**
   * @return the size of a ROM next to the table that is linked instead of copied, see {@link RomFileCopy}
   */
  private long getLinkedRomSize(@NonNull Game game, @NonNull GameEmulator target) {
    File rom = folderLookupService.getRomFile(game);
    boolean nextToTable = rom != null && rom.isFile() && rom.toPath().toAbsolutePath().startsWith(game.getGameFolder().toPath().toAbsolutePath());
    return nextToTable && RomFileCopy.isLinkable(rom, target.getGamesFolder()) ? rom.length() : 0;
  }

  /**
   * The files that are copied from the shared folders of the source into the table folder or, for targets with the same
   * layout, into the shared folders of the target unless both installations use the same ones.
   */
  private long getAssetsSize(@NonNull Game game, @NonNull GameEmulator target, boolean skipVPinMAMEFiles) {
    boolean perTable = target.isPerTableFileStructureSupported();
    GameEmulator source = game.getEmulator();
    long size = 0;
    if (perTable) {
      PupPack pupPack = pupPacksService.getPupPack(game);
      size += pupPack != null ? getSize(pupPack.getPupPackFolder()) : 0;
    }
    if (perTable || !Objects.equals(source.getInstallationFolder(), target.getInstallationFolder())) {
      size += musicService.getMp3Files(game).stream().mapToLong(File::length).sum();
      size += getSize(dmdService.getDmdFolder(game));
    }
    if (perTable ? !skipVPinMAMEFiles : !Objects.equals(source.getMameFolder(), target.getMameFolder())) {
      size += getSize(altSoundService.getAltSoundFolder(game));
      size += altColorService.getAltColorFolders(game).stream().mapToLong(MoveCopySpaceService::getSize).sum();
      File rom = folderLookupService.getRomFile(game);
      if (rom != null && rom.isFile()) {
        size += (RomFileCopy.isLinkable(rom, target.getGamesFolder()) ? 0 : rom.length()) + vPinMameService.getParentRomFiles(rom).stream().mapToLong(File::length).sum();
      }
    }
    return size;
  }

  private static long getTableFilesSize(@NonNull Game game) {
    File backglass = game.getDirectB2SFile();
    return getSize(game.getGameFile()) + getSize(backglass)
        + BackglassNamingHelper.getSiblingBackglassFiles(backglass).stream().mapToLong(MoveCopySpaceService::getSize).sum();
  }

  private long getMediaSize(@NonNull Game game) {
    FrontendMedia media = frontendService.getGameMedia(game);
    return media == null ? 0 : media.getMedia().values().stream().flatMap(List::stream).map(FrontendMediaItem::getFile)
        .filter(Objects::nonNull).mapToLong(MoveCopySpaceService::getSize).sum();
  }

  private static long getSize(@Nullable File file) {
    return file != null && file.exists() ? FileUtils.sizeOf(file) : 0;
  }

  @NonNull
  private static Drive getDrive(@NonNull Map<FileStore, Drive> drives, @NonNull File folder) throws IOException {
    File existing = folder.getAbsoluteFile();
    while (!existing.exists() && existing.getParentFile() != null) {
      existing = existing.getParentFile();
    }
    FileStore store = Files.getFileStore(existing.toPath());
    String name = OSUtil.isWindows() ? String.valueOf(existing.toPath().getRoot()) : folder.getAbsolutePath();
    return drives.computeIfAbsent(store, s -> new Drive(name, s));
  }
}
