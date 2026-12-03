package de.mephisto.vpin.server.puppack;

import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.Job;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UnpackProgress;
import de.mephisto.vpin.restclient.util.UnzipChangeListener;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Collections;
import de.mephisto.vpin.server.util.ServerMessages;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Locale;

public class PupPackInstallerJob implements Job {
  private final static Logger LOG = LoggerFactory.getLogger(PupPackInstallerJob.class);

  private final PupPacksService pupPacksService;
  private final File pupTmpArchive;
  private final File pupVideosFolder;
  private final String pupPackFolderInArchive;

  @NonNull
  private final String rom;

  private final boolean async;

  // Resolved eagerly in the constructor, which always runs on the HTTP request thread.
  // execute() runs later on the async job-worker thread, where RequestContextHolder is empty.
  private final Locale locale;

  public PupPackInstallerJob(@NonNull PupPacksService pupPacksService, @NonNull File pupTmpArchive, @NonNull File pupVideosFolder, @NonNull String pupPackFolderInArchive, @NonNull String rom, boolean async) {
    this.pupPacksService = pupPacksService;
    this.pupTmpArchive = pupTmpArchive;
    this.pupVideosFolder = pupVideosFolder;
    this.pupPackFolderInArchive = pupPackFolderInArchive;
    this.rom = rom;
    this.async = async;
    this.locale = resolveLocale();
  }

  @Override
  public void execute(JobDescriptor result) {
    File pupFolder = new File(pupVideosFolder, rom);
    LOG.info("Starting PUP pack installation of '{}' to '{}', using archive root folder + '{}' and ROM '{}'", pupTmpArchive.getAbsolutePath(), pupFolder.getAbsolutePath(), pupPackFolderInArchive, rom);
    // the job counts as finished with 1, so this value is set at the end
    try (UnpackProgress ignored = UnpackProgress.start(percent -> result.setProgress(Math.min(percent, 0.99)))) {
      PackageUtil.unpackTargetFolder(pupTmpArchive, pupFolder, pupPackFolderInArchive, Collections.emptyList(), new UnzipChangeListener() {
        @Override
        public boolean unzipping(String name, int index, int total) {
          result.setStatus(ServerMessages.get("puppack.install.status", locale, index, total));

          boolean cancelled = result.isCancelled();
          return !cancelled;
        }

        @Override
        public void onError(String error) {
          result.setError(error);
        }
      });
    }

    if (!result.isCancelled()) {
      result.setProgress(1);
    }

    if (async && pupTmpArchive.exists() & pupTmpArchive.delete()) {
      LOG.error("Delete temporary PUP pack archive {}", pupTmpArchive.getAbsolutePath());
    }

    pupPacksService.loadPupPack(rom);
  }

  private Locale resolveLocale() {
    try {
      ServletRequestAttributes attrs =
          (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
      if (attrs != null) {
        String lang = attrs.getRequest().getHeader("Accept-Language");
        return ServerMessages.parseLocale(lang);
      }
    }
    catch (Exception ignored) {}
    return Locale.ENGLISH;
  }

}
