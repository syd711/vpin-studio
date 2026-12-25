package de.mephisto.vpin.server.patcher;

import de.mephisto.vpin.restclient.assets.AssetType;
import de.mephisto.vpin.restclient.games.descriptors.UploadDescriptor;
import de.mephisto.vpin.restclient.games.descriptors.UploadType;
import de.mephisto.vpin.restclient.util.PackageUtil;
import de.mephisto.vpin.restclient.util.UploaderAnalysis;
import de.mephisto.vpin.server.games.*;
import de.mephisto.vpin.server.util.ServerMessages;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static de.mephisto.vpin.server.VPinStudioServer.Features;

@RestController
@RequestMapping(API_SEGMENT + "patcher")
public class PatchingResource {
  private final static Logger LOG = LoggerFactory.getLogger(PatchingResource.class);

  @Autowired
  private PatchingService patchingService;

  @Autowired
  private GameService gameService;

  @Autowired
  private GameMediaService gameMediaService;

  @Autowired
  private UniversalUploadService universalUploadService;

  @Autowired
  private GameLifecycleService gameLifecycleService;

  @PostMapping("/process")
  public UploadDescriptor processUploaded(@RequestBody UploadDescriptor uploadDescriptor) {
    Thread.currentThread().setName("Patcher Upload Thread");
    long start = System.currentTimeMillis();
    Game game = gameService.getGame(uploadDescriptor.getGameId());
    LOG.info("*********** Patching {} ****************", game.getGameDisplayName());
    try {
      File tempFile = new File(uploadDescriptor.getTempFilename());
      UploaderAnalysis analysis = new UploaderAnalysis(Features.PUPPACKS_ENABLED, tempFile);
      analysis.analyze();
      analysis.setExclusions(uploadDescriptor.getExcludedFiles(), uploadDescriptor.getExcludedFolders());

      File difFile = tempFile;
      if (analysis.isArchive()) {
        String patchFile = analysis.getPatchFile();
        difFile = File.createTempFile("patch", ".dif");
        uploadDescriptor.getTempFiles().add(difFile);
        PackageUtil.unpackTargetFile(tempFile, difFile, patchFile);
      }

      File temporaryVpxFile = File.createTempFile("patched", ".vpx");
      uploadDescriptor.getTempFiles().add(temporaryVpxFile);

      //patch table
      String error = patchingService.patch(game, difFile, temporaryVpxFile);
      if (!StringUtils.isEmpty(error)) {
        throw new UnsupportedOperationException(error);
      }
      if (temporaryVpxFile.length() == 0) {
        throw new UnsupportedOperationException(ServerMessages.msg("upload.error.patch_empty"));
      }

      //apply game media or replace file
      if (uploadDescriptor.getUploadType().equals(UploadType.uploadAndClone)) {
        gameMediaService.uploadAndClone(temporaryVpxFile, uploadDescriptor, analysis);
      }
      else if (uploadDescriptor.getUploadType().equals(UploadType.uploadAndReplace)) {
        gameMediaService.replaceWithPatchedTable(game, temporaryVpxFile, uploadDescriptor);
      }
      else {
        throw new UnsupportedOperationException("Invalid upload type: " + uploadDescriptor.getUploadType());
      }

      //process additional assets of the archive
      if (analysis.isArchive()) {
        universalUploadService.processGameAssets(uploadDescriptor, analysis);
      }

      if (uploadDescriptor.getUploadType().equals(UploadType.uploadAndClone) && uploadDescriptor.getGameId() > 0) {
        Game clone = gameService.getGame(uploadDescriptor.getGameId());
        if (clone != null) {
          gameMediaService.completePerTableInstallation(clone);
        }
      }
    }
    catch (Exception e) {
      LOG.error("Processing \"{}\" failed: {}", uploadDescriptor.getTempFilename(), e.getMessage(), e);
      uploadDescriptor.setError(e.getMessage());
    }
    finally {
      uploadDescriptor.finalizeUpload();
      LOG.info("Import finished, took {} ms.", (System.currentTimeMillis() - start));
      gameLifecycleService.notifyGameAssetsChanged(game.getId(), AssetType.DIF, null);
      if (uploadDescriptor.getGameId() > 0 && uploadDescriptor.getGameId() != game.getId()) {
        gameLifecycleService.notifyGameAssetsChanged(uploadDescriptor.getGameId(), AssetType.DIF, null);
      }
    }
    LOG.info("****************************** /Patcher Finished *************************************");
    return uploadDescriptor;
  }
}
