package de.mephisto.vpin.restclient.vpxz;

import tools.jackson.core.JacksonException;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.SerializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;
import de.mephisto.vpin.restclient.frontend.TableDetails;
import net.lingala.zip4j.ZipFile;
import net.lingala.zip4j.model.FileHeader;
import org.apache.commons.io.FileUtils;
import org.apache.commons.io.FilenameUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.lang.invoke.MethodHandles;
import java.util.List;

public class VpxzArchiveUtil {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private static final JsonMapper objectMapper;

  static {
      objectMapper = JsonMapper.builder()
              .enable(SerializationFeature.INDENT_OUTPUT)
              .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
              .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
              .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
              .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
              .build();
  }

  public static ZipFile createZipFile(File target) {
    return new ZipFile(target);
  }

  /**
   * The two JSON entries of a .vpxz file.
   *
   * @param tableDetails null when the file is not a valid .vpxz file
   */
  public record ArchiveInfo(@Nullable TableDetails tableDetails, @Nullable VPXZPackageInfo packageInfo) {
  }

  /**
   * Reads the table details and the package info with a single pass over the zip directory, streamed without temporary files.
   */
  @NonNull
  public static ArchiveInfo readArchiveInfo(@NonNull File file) throws IOException {
    try (ZipFile zipFile = createZipFile(file)) {
      String tableDetailsJson = readEntry(zipFile, TableDetails.ARCHIVE_FILENAME);
      String packageInfoJson = readEntry(zipFile, VPXZPackageInfo.PACKAGE_INFO_JSON_FILENAME);
      TableDetails tableDetails = tableDetailsJson != null ? objectMapper.readValue(tableDetailsJson, TableDetails.class) : null;
      VPXZPackageInfo packageInfo = packageInfoJson != null ? objectMapper.readValue(packageInfoJson, VPXZPackageInfo.class) : null;
      return new ArchiveInfo(tableDetails, packageInfo);
    }
  }

  @Nullable
  private static String readEntry(ZipFile zipFile, String name) throws IOException {
    FileHeader header = zipFile.getFileHeader(name);
    if (header == null) {
      return null;
    }
    try (InputStream in = zipFile.getInputStream(header)) {
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
  }

  public static TableDetails readTableDetails(File file) throws JacksonException {
    ZipFile zipFile = VpxzArchiveUtil.createZipFile(file);
    try {
      String text = readStringFromZip(zipFile, TableDetails.ARCHIVE_FILENAME);
      if (text != null) {
        return objectMapper.readValue(text, TableDetails.class);
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read {}: {}", TableDetails.ARCHIVE_FILENAME, e.getMessage(), e);
    }
    finally {
      try {
        zipFile.close();
      }
      catch (IOException e) {
        //ignore
      }
    }
    return null;
  }

  public static VPXZPackageInfo readPackageInfo(File file) throws Exception {
    ZipFile zipFile = createZipFile(file);
    try {
      String text = readStringFromZip(zipFile, VPXZPackageInfo.PACKAGE_INFO_JSON_FILENAME);
      if (text != null) {
        return objectMapper.readValue(text, VPXZPackageInfo.class);
      }
    }
    finally {
      zipFile.close();
    }
    return null;
  }

  @Nullable
  public static String readStringFromZip(ZipFile zipFile, String fileName) throws Exception {
    File target = null;
    try {
      target = extractFile(zipFile, fileName);
      return target != null ? FileUtils.readFileToString(target, "utf8") : null;
    }
    finally {
      if (target != null && target.exists() && !target.delete()) {
        LOG.info("Failed to delete {}", fileName);
      }
    }
  }

  public static boolean extractFolder(@NonNull File archiveFile, @NonNull File targetFolder, @Nullable String archiveFolder, @NonNull List<String> suffixAllowList) {
    ZipFile zipFile = createZipFile(archiveFile);
    try {
      List<FileHeader> fileHeaders = zipFile.getFileHeaders();
      for (FileHeader fileHeader : fileHeaders) {
        if (fileHeader.isDirectory()) {
          //ignore
        }
        else {
          String entryName = fileHeader.getFileName().replaceAll("\\\\", "/");
          String suffix = FilenameUtils.getExtension(entryName);
          boolean isTargetFolder = archiveFolder == null || entryName.startsWith(archiveFolder);
          if (suffixAllowList.isEmpty() || suffixAllowList.contains(suffix.toLowerCase()) || isTargetFolder) {
            String itempath = entryName;
            if (archiveFolder != null) {
              if (!itempath.startsWith(archiveFolder)) {
                continue;
              }
              itempath = itempath.substring(archiveFolder.length());
            }
            File target = new File(targetFolder, itempath);
            // delete existing file and don't simply write in it
            // that would corrupt the file in case conten tto be comied is smaller than previous size
            if (target.isFile() && target.exists() && !target.delete()) {
              LOG.error("Failed to delete existing unrar target file {}", target.getAbsolutePath());
            }
            else {
              // folder creation
              File parent = target.getParentFile();
              if (!parent.isDirectory() && !parent.mkdirs()) {
                throw new IOException("Failed to create directory " + parent);
              }
            }
            zipFile.extractFile(fileHeader, target.getParentFile().getAbsolutePath(), target.getName());
            LOG.info("Encrypted unzipped \"{}\": {}", target.getAbsolutePath(), itempath);
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to extract folder {} from {}: {}", archiveFolder, archiveFile.getAbsolutePath(), e.getMessage(), e);
    }
    finally {
      try {
        zipFile.close();
      }
      catch (IOException e) {
        //ignore
      }
    }
    return false;
  }

  public static boolean extractFile(File archiveFile, File targetFile, String name) {
    ZipFile zipFile = createZipFile(archiveFile);
    FileHeader fileHeader = null;
    try {
      fileHeader = zipFile.getFileHeader(name);
      if (fileHeader == null) {
        List<FileHeader> fileHeaders = zipFile.getFileHeaders();
        for (FileHeader header : fileHeaders) {
          if (header.getFileName().endsWith(name)) {
            fileHeader = header;
            break;
          }
        }
      }

      if (fileHeader == null) {
        LOG.error("No matching file {} found in {}", name, archiveFile.getAbsolutePath());
        return false;
      }

      if (targetFile.exists() && targetFile.isFile() && !targetFile.delete()) {
        LOG.error("Failed to delete target extraction file {}", targetFile.getAbsolutePath());
        return false;
      }

      zipFile.extractFile(fileHeader, targetFile.getParentFile().getAbsolutePath(), targetFile.getName());
      if (targetFile.exists()) {
        LOG.info("Written temporary vpa archive file {} / {}", targetFile.getAbsolutePath(), de.mephisto.vpin.restclient.util.FileUtils.readableFileSize(targetFile.length()));
        return true;
      }
    }
    catch (Exception e) {
      LOG.error("Failed to extract {} from {}: {}", fileHeader, archiveFile.getAbsolutePath(), e.getMessage(), e);
    }
    finally {
      try {
        zipFile.close();
      }
      catch (IOException e) {
        //ignore
      }
    }
    return false;
  }

  public static File extractFile(ZipFile zipFile, String fileName) {
    try {
      File tmp = File.createTempFile(fileName, ".tmp");
      if (tmp.exists() && !tmp.delete()) {
        LOG.error("Failed to delete {}", tmp.getAbsolutePath());
      }
      FileHeader fileHeader = zipFile.getFileHeader(fileName);
      zipFile.extractFile(fileHeader, tmp.getParentFile().getAbsolutePath(), tmp.getName());
      tmp.deleteOnExit();
      return tmp;
    }
    catch (Exception e) {
      LOG.info("Failed to extract {} from vpa archive {}: {}", fileName, zipFile.getFile().getAbsolutePath(), e.getMessage());
    }
    return null;
  }

  public static String contains(File file, String suffix) {
    ZipFile zipFile = createZipFile(file);
    try {
      List<FileHeader> fileHeaders = zipFile.getFileHeaders();
      String contains = null;
      for (FileHeader fileHeader : fileHeaders) {
        String name = fileHeader.toString();
        if (name.equalsIgnoreCase(suffix)) {
          contains = name;
          break;
        }
      }
      return contains;
    }
    catch (Exception e) {
      LOG.error("Failed to search zip file: {}", e.getMessage(), e);
    }
    finally {
      try {
        zipFile.close();
      }
      catch (IOException e) {
        //ignore
      }
    }
    return null;
  }
}
