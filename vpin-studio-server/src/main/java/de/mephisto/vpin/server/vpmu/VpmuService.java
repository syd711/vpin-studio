package de.mephisto.vpin.server.vpmu;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.restclient.jobs.JobType;
import de.mephisto.vpin.restclient.vpmu.VpmuRomInfo;
import de.mephisto.vpin.restclient.vpmu.VpmuRomOptions;
import de.mephisto.vpin.restclient.vpmu.VpmuRomSets;
import de.mephisto.vpin.restclient.vpx.VpxPlugins;
import de.mephisto.vpin.server.components.facades.VpmuComponent;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.games.GameLifecycleService;
import de.mephisto.vpin.server.jobs.JobService;
import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.server.vpinmame.VPinMameService;
import de.mephisto.vpin.server.vpx.BackglassPluginInstaller;
import de.mephisto.vpin.server.vpx.FolderLookupService;
import de.mephisto.vpin.server.vpx.VpxSettingsService;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Creates the ROM of a table with VPMU from the software of the machine, which the user has to provide.
 */
@Service
public class VpmuService {
  private final static Logger LOG = LoggerFactory.getLogger(VpmuService.class);

  @Autowired
  private VpmuComponent vpmuComponent;

  @Autowired
  private VpmuUploads vpmuUploads;

  @Autowired
  private FolderLookupService folderLookupService;

  @Autowired
  private VPinMameService vPinMameService;

  @Autowired
  private VpxSettingsService vpxSettingsService;

  @Autowired
  private BackglassPluginInstaller pluginInstaller;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @Autowired
  private JobService jobService;

  @NonNull
  public VpmuRomInfo getRomInfo(@NonNull Game game) {
    VpmuRomInfo info = new VpmuRomInfo();
    info.setInstalled(vpmuComponent.isInstalled());
    info.setInstalledVersion(vpmuComponent.getInstalledVersion());
    info.setRom(game.getRom());
    info.setUploadSpace(vpmuUploads.getUsableSpace());
    GameEmulator emulator = game.getEmulator();
    if (emulator != null && emulator.isVpxEmulator()) {
      info.setEmulatorName(emulator.getName());
      info.setRomFolder(folderLookupService.getRomFolder(game).getAbsolutePath());
      info.setRomExists(vPinMameService.isRomExists(game));
      info.setPluginEnabled(vpxSettingsService.isPluginEnabled(emulator, VpxPlugins.VPMU));
    }
    return info;
  }

  /**
   * Starts the creation of the ROM as a job. An existing ROM is replaced, uploaded files are deleted afterwards.
   */
  @NonNull
  public JobDescriptor createRom(@NonNull Game game, @NonNull VpmuRomOptions options) {
    boolean offered = false;
    try {
      JobDescriptor jobDescriptor = offerJob(game, options);
      offered = jobDescriptor.getJob() != null;
      return jobDescriptor;
    }
    finally {
      if (!offered) {
        deleteUploads(options);
      }
    }
  }

  void deleteUploads(@NonNull VpmuRomOptions options) {
    vpmuUploads.delete(options.getUploads());
  }

  @NonNull
  private JobDescriptor offerJob(@NonNull Game game, @NonNull VpmuRomOptions options) {
    if (!vpmuComponent.isInstalled()) {
      return JobDescriptorFactory.error(ServerMessages.msg("vpmu.error.not_installed"));
    }
    String rom = game.getRom();
    GameEmulator emulator = game.getEmulator();
    if (emulator == null || !emulator.isVpxEmulator() || !VpmuRomSets.isSupported(rom)) {
      return JobDescriptorFactory.error(ServerMessages.msg("vpmu.error.not_supported", StringUtils.defaultString(rom)));
    }
    List<File> files = new ArrayList<>();
    if (options.getFiles() != null) {
      options.getFiles().stream().filter(f -> !StringUtils.isBlank(f)).map(f -> new File(f.trim())).forEach(files::add);
    }
    if (options.getUploads() != null) {
      for (String upload : options.getUploads()) {
        File file = vpmuUploads.getFile(upload);
        if (file == null) {
          return JobDescriptorFactory.error(ServerMessages.msg("vpmu.error.upload_missing"));
        }
        files.add(file);
      }
    }
    if (files.isEmpty()) {
      return JobDescriptorFactory.error(ServerMessages.msg("vpmu.error.no_files"));
    }
    for (File file : files) {
      if (!file.isAbsolute() || !file.exists()) {
        return JobDescriptorFactory.error(ServerMessages.msg("vpmu.error.file_not_found", file.getPath()));
      }
    }

    File romFolder = folderLookupService.getRomFolder(game).getAbsoluteFile();
    Locale locale = ServerMessages.requestLocale();
    JobDescriptor jobDescriptor = new JobDescriptor(JobType.VPMU_ROM);
    jobDescriptor.setTitle(ServerMessages.get("vpmu.title", locale, rom));
    jobDescriptor.setGameId(game.getId());
    jobDescriptor.setJob(new VpmuRomJob(this, game.getId(), rom, romFolder, files, options,
        pluginInstaller.getInstalledPluginFolder(emulator, VpxPlugins.VPMU), locale));
    jobService.offer(jobDescriptor);
    LOG.info("Offered VPMU job for ROM \"{}\", target folder {}", rom, romFolder.getAbsolutePath());
    return jobDescriptor;
  }

  @NonNull
  File getExecutable() {
    return vpmuComponent.getExecutable();
  }

  void jobStarted() {
    vpmuComponent.buildStarted();
  }

  void jobFinished() {
    vpmuComponent.buildFinished();
  }

  /**
   * Called by the job once the ROMs are in the ROM folder.
   */
  void installed(int gameId, @NonNull List<String> roms) {
    roms.forEach(vPinMameService::clearValidation);
    gameLifecycleService.notifyGameAssetsChanged(gameId, AssetType.ROM, roms.getFirst());
  }

  /**
   * The folders for the parts VPMU downloads, next to the plugin that uses them.
   */
  @NonNull
  static List<String> createPartsArguments(@Nullable File pluginFolder) {
    if (pluginFolder == null) {
      return List.of();
    }
    return List.of("--python", new File(pluginFolder, "python").getAbsolutePath(), "--unity", new File(pluginFolder, "unity").getAbsolutePath(),
        "--godot", new File(pluginFolder, "godot").getAbsolutePath(), "--mpf", new File(pluginFolder, "mpf").getAbsolutePath());
  }
}
