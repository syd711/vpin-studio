package de.mephisto.vpin.server.vpxz;

import de.mephisto.vpin.server.util.ServerMessages;
import de.mephisto.vpin.restclient.games.descriptors.VPXZExportDescriptor;
import de.mephisto.vpin.restclient.vpxz.VPXZDescriptorRepresentation;
import de.mephisto.vpin.restclient.util.FileUtils;
import de.mephisto.vpin.restclient.vpxz.VPXZInstallStatus;
import de.mephisto.vpin.restclient.vpxz.VPXZType;
import de.mephisto.vpin.restclient.vpxz.VpxzArchiveUtil;
import de.mephisto.vpin.restclient.vpxz.VPXZSourceRepresentation;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;
import de.mephisto.vpin.restclient.jobs.JobDescriptorFactory;
import de.mephisto.vpin.restclient.vpxz.models.Tables;
import de.mephisto.vpin.restclient.vpxz.models.Version;
import de.mephisto.vpin.server.util.UploadUtil;
import org.apache.commons.io.FilenameUtils;
import org.apache.commons.io.IOUtils;
import org.apache.commons.lang3.StringUtils;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletResponse;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "vpxz")
public class VPXZResource {
  private final static Logger LOG = LoggerFactory.getLogger(VPXZResource.class);

  @Autowired
  private VPXZService vpxzService;

  @PostMapping("/create")
  public JobDescriptor createVPXZ(@RequestBody VPXZExportDescriptor descriptor) {
    // only offers a single job, the locale must be resolved on the request thread
    String error = vpxzService.createVpxz(descriptor, ServerMessages.requestLocale());
    return JobDescriptorFactory.error(error);
  }

  @GetMapping("/vpxfiles/{forceReload}")
  public List<String> getVpxStandaloneFiles(@PathVariable("forceReload") boolean forceReload) {
    return vpxzService.getVpxStandaloneFiles(forceReload);
  }

  @DeleteMapping("/device/{uuid}")
  public boolean deleteFromDevice(@PathVariable("uuid") String uuid) {
    return vpxzService.deleteFromDevice(uuid);
  }

  @GetMapping("/device/ping")
  public Version ping() {
    return vpxzService.ping();
  }

  @GetMapping("/device/tables")
  public Tables getTables() {
    return vpxzService.getMobileDeviceTables();
  }

  @PostMapping("/device/install")
  public VPXZInstallStatus install(@RequestBody VPXZDescriptorRepresentation descriptor) {
    // the file is resolved by source and name, the absolute path sent by the client is not trusted
    long sourceId = descriptor.getSource() != null ? descriptor.getSource().getId() : -1;
    return vpxzService.install(sourceId, descriptor.getFilename(), ServerMessages.requestLocale());
  }

  @GetMapping("/device/cancelinstall")
  public boolean cancelInstall() {
    return vpxzService.cancelInstall();
  }

  @GetMapping("/device/installstatus")
  public VPXZInstallStatus getInstallStatus() {
    return vpxzService.getInstallStatus();
  }

  @GetMapping()
  public List<VPXZDescriptorRepresentation> getVPXZFiles() {
    List<VPXZDescriptor> descriptors = vpxzService.getVPXZDescriptors();
    return toRepresentation(descriptors);
  }

  @GetMapping("/{sourceId}")
  public List<VPXZDescriptorRepresentation> getVPXZFiles(@PathVariable("sourceId") long sourceId) {
    List<VPXZDescriptor> descriptors = vpxzService.getVPXZDescriptors(sourceId);
    return toRepresentation(descriptors);
  }

  @NonNull
  private List<VPXZDescriptorRepresentation> toRepresentation(List<VPXZDescriptor> descriptors) {
    List<VPXZDescriptorRepresentation> result = new ArrayList<>();
    for (VPXZDescriptor VPXZDescriptor : descriptors) {
      VPXZDescriptorRepresentation descriptorRepresentation = toRepresentation(VPXZDescriptor);
      result.add(descriptorRepresentation);
    }
    return result;
  }

  @GetMapping("/sources")
  public List<VPXZSourceRepresentation> getSources() {
    return vpxzService.getVPXMobileSources().stream().map(source -> toRepresentation(source)).collect(Collectors.toList());
  }

  @DeleteMapping("/{sourceId}/{filename}")
  public boolean deleteVPXMobile(@PathVariable("sourceId") long sourceId,
                                 @PathVariable("filename") String filename) {
    return vpxzService.deleteVPXZ(sourceId, filename);
  }

  @DeleteMapping("/source/{id}")
  public boolean deleteArchiveSource(@PathVariable("id") long id) {
    return vpxzService.deleteVPXMobileSource(id);
  }

  @GetMapping("/game/{id}")
  public List<VPXZDescriptorRepresentation> getVPXFilesForGame(@PathVariable("id") int gameId) {
    List<VPXZDescriptor> VPXZDescriptors = vpxzService.getVPXZDescriptorForGame(gameId);
    return toRepresentation(VPXZDescriptors);
  }

  @GetMapping("/invalidate")
  public boolean invalidateCache() {
    vpxzService.invalidateCache();
    return true;
  }

  @GetMapping("/download/file/{sourceId}/{filename}")
  public void downloadVPXZFile(@PathVariable("sourceId") long sourceId,
                               @PathVariable("filename") String fn,
                               HttpServletResponse response) {
    // the client URL-encodes the name before the URI template encodes it again, so it is decoded twice
    String filename = URLDecoder.decode(fn, StandardCharsets.UTF_8);
    VPXZDescriptor descriptor = vpxzService.getVPXZDescriptor(sourceId, filename);
    VPXZSourceAdapter sourceAdapter = vpxzService.getVPXMobileSourceAdapter(sourceId);
    if (descriptor == null || sourceAdapter == null) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, ServerMessages.msg("vpxz.error.not_found", filename));
    }

    File file = sourceAdapter.getFile(descriptor.getFilename());
    if (file != null && file.isFile()) {
      response.setContentLengthLong(file.length());
    }
    response.setHeader("Content-Disposition", ContentDisposition.attachment().filename(descriptor.getFilename(), StandardCharsets.UTF_8).build().toString());

    // a download does not change the folder, so the cache stays valid
    try (InputStream in = sourceAdapter.getVPXMobileInputStream(descriptor)) {
      OutputStream out = response.getOutputStream();
      IOUtils.copy(in, out);
      response.flushBuffer();
      LOG.info("Finished download of \"{}\"", descriptor.getFilename());
    }
    catch (IOException ex) {
      LOG.info("Error writing archive to output stream. Filename was '{}'", filename, ex);
      throw new RuntimeException("IOError writing file to output stream");
    }
  }

  @PostMapping("/upload")
  public JobDescriptor uploadArchive(@RequestParam(value = "file", required = false) MultipartFile file,
                                     @RequestParam("objectId") Integer repositoryId) {
    File out = null;
    try {
      if (file == null) {
        LOG.error("VPXZ upload request did not contain a file object.");
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.upload_failed", "no file"));
      }
      // only the name, a client could send a path
      String filename = FilenameUtils.getName(file.getOriginalFilename());
      if (StringUtils.isEmpty(filename) || !VPXZType.VPXZ.name().equalsIgnoreCase(FilenameUtils.getExtension(filename))) {
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.invalid_file"));
      }

      VPXZSourceAdapter sourceAdapter = vpxzService.getVPXMobileSourceAdapter(repositoryId);
      if (sourceAdapter == null) {
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.upload_failed", "unknown repository " + repositoryId));
      }
      File folder = new File(sourceAdapter.getVPXZSource().getLocation());
      if (!folder.isDirectory()) {
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.folder_missing", folder.getAbsolutePath()));
      }

      // an existing file is never overwritten by an upload
      out = FileUtils.uniqueFile(new File(folder, filename));
      if (!UploadUtil.upload(file, out)) {
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.upload_failed", filename));
      }

      VpxzArchiveUtil.ArchiveInfo info = VpxzArchiveUtil.readArchiveInfo(out);
      if (info.tableDetails() == null) {
        LOG.warn("Uploaded file {} is not a valid .vpxz file, deleting it.", out.getAbsolutePath());
        deleteUpload(out);
        return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.invalid_vpxz", filename));
      }
      sourceAdapter.refresh(out.getName());
    }
    catch (Exception e) {
      LOG.error("VPXZ upload failed: {}", e.getMessage(), e);
      if (out != null) {
        deleteUpload(out);
      }
      return JobDescriptorFactory.error(ServerMessages.msg("vpxz.error.upload_failed", e.getMessage()));
    }
    return JobDescriptorFactory.error(null);
  }

  private static void deleteUpload(File out) {
    if (out.exists() && !out.delete()) {
      LOG.error("Failed to delete invalid upload {}", out.getAbsolutePath());
    }
  }

  @PostMapping("/save")
  public VPXZSourceRepresentation save(@RequestBody VPXZSourceRepresentation VPXZSourceRepresentation) {
    VPXZSource update = vpxzService.save(VPXZSourceRepresentation);
    return toRepresentation(update);
  }


  private VPXZSourceRepresentation toRepresentation(VPXZSource source) {
    VPXZSourceRepresentation representation = new VPXZSourceRepresentation();
    representation.setType(source.getType());
    representation.setLocation(source.getLocation());
    representation.setName(source.getName());
    representation.setId(source.getId());
    representation.setLogin(source.getLogin());
    representation.setPassword(source.getPassword());
    representation.setEnabled(source.isEnabled());
    representation.setSettings(source.getSettings());
    representation.setAuthenticationType(source.getAuthenticationType());
    return representation;
  }

  private VPXZDescriptorRepresentation toRepresentation(VPXZDescriptor descriptor) {
    VPXZSourceRepresentation source = toRepresentation(descriptor.getSource());
    VPXZDescriptorRepresentation representation = new VPXZDescriptorRepresentation();
    representation.setFilename(descriptor.getFilename());
    representation.setTableDetails(descriptor.getTableDetails());
    representation.setCreatedAt(descriptor.getCreatedAt());
    representation.setSize(descriptor.getSize());
    representation.setAbsoluteFileName(descriptor.getAbsoluteFileName());
    representation.setArchiveType(FilenameUtils.getExtension(descriptor.getFilename()));

    representation.setPackageInfo(descriptor.getPackageInfo());
    representation.setSource(source);
    return representation;
  }
}
