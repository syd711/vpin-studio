package de.mephisto.vpin.server.altsound;

import de.mephisto.vpin.restclient.altsound.AltSound;
import de.mephisto.vpin.restclient.altsound.AltSoundFormats;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.apache.commons.configuration2.INIConfiguration;
import org.apache.commons.configuration2.SubnodeConfiguration;
import org.apache.commons.io.FileUtils;
import org.apache.commons.lang3.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Collection;

public class AltSoundLoaderFactory {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  @Nullable
  public static AltSound create(@NonNull File altSoundFolder) {
    File ini = new File(altSoundFolder, "altsound.ini");
    File gSoundCsv = new File(altSoundFolder, "g-sound.csv");
    File altSoundCsv = new File(altSoundFolder, "altsound.csv");

    AltSound altSound = new AltSound();
    altSound.setName(altSoundFolder.getParentFile().getName());
    altSound.setFolder(altSoundFolder.getAbsolutePath());

    if (ini.exists() || gSoundCsv.exists() || altSoundCsv.exists()) {
      altSound.setName(altSoundFolder.getParentFile().getName());
      return altSound;
    }
    return null;
  }

  @NonNull
  public static AltSound load(@NonNull AltSound altSound) {
    String folder = altSound.getFolder();
    File altSoundFolder = new File(folder);
    return load(altSoundFolder);
  }

  @NonNull
  public static AltSound load(@NonNull File altSoundFolder) {
    try {
      File ini = new File(altSoundFolder, "altsound.ini");
      File gSoundCsv = new File(altSoundFolder, "g-sound.csv");
      File altSoundCsv = new File(altSoundFolder, "altsound.csv");

      if (ini.exists()) {
        INIConfiguration iniConfiguration = new INIConfiguration();
        iniConfiguration.setCommentLeadingCharsUsedInInput(";");
        iniConfiguration.setSeparatorUsedInOutput("=");
        iniConfiguration.setSeparatorUsedInInput("=");

        FileReader fileReader = new FileReader(ini);
        try {
          iniConfiguration.read(fileReader);
        }
        finally {
          fileReader.close();
        }

        SubnodeConfiguration formatNode = iniConfiguration.getSection("format");
        if (formatNode != null) {
          String format = StringUtils.trim(formatNode.getString("format"));
          if (format != null && format.equalsIgnoreCase(AltSoundFormats.gsound) && gSoundCsv.exists()) {
            AltSound altSound = new AltSound2Loader(iniConfiguration, gSoundCsv).load();
            altSound.setFolder(altSoundFolder.getAbsolutePath());
            return altSound;
          }
          else if (altSoundCsv.exists()) {
            AltSound altSound = new AltSoundLoader(altSoundCsv).load();
            AltSound2Loader.loadSystemOptions(altSound, iniConfiguration);
            altSound.setFolder(altSoundFolder.getAbsolutePath());
            return altSound;
          }
          else if (AltSoundFormats.legacy.equalsIgnoreCase(format)) {
            return loadLegacy(altSoundFolder);
          }
        }
      }
      else if (gSoundCsv.exists()) {
        //init file does not exists, but g-sound.csv, which means that the table has not been started yet.
        AltSound altSound = new AltSound();
        altSound.setFolder(altSoundFolder.getAbsolutePath());
        altSound.setName(gSoundCsv.getParentFile().getName());
        altSound.setFormat(AltSoundFormats.gsound);
        altSound.setFilesize(-1);
        return altSound;
      }
      else if (altSoundCsv.exists()) {
        return new AltSoundLoader(altSoundCsv).load();
      }
    }
    catch (Exception e) {
      LOG.error("Failed to load altsound: {}", e.getMessage(), e);
    }

    LOG.warn("Failed to resolve altsound for folder {}", altSoundFolder.getAbsolutePath());
    return new AltSound();
  }

  /**
   * Packs without a CSV file, the samples are found by their folder names.
   */
  @NonNull
  private static AltSound loadLegacy(@NonNull File altSoundFolder) {
    Collection<File> files = FileUtils.listFiles(altSoundFolder, new String[]{"ogg", "mp3", "wav", "flac"}, true);
    AltSound altSound = new AltSound();
    altSound.setName(altSoundFolder.getName());
    altSound.setFolder(altSoundFolder.getAbsolutePath());
    altSound.setFormat(AltSoundFormats.legacy);
    altSound.setModificationDate(OffsetDateTime.ofInstant(Instant.ofEpochMilli(altSoundFolder.lastModified()), ZoneId.systemDefault()));
    altSound.setFiles(files.size());
    altSound.setFilesize(files.stream().mapToLong(File::length).sum());
    return altSound;
  }

}
