package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;
import de.mephisto.vpin.restclient.directb2s.DirectB2SData;
import de.mephisto.vpin.restclient.directb2s.DirectB2SDataScore;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.xml.sax.Attributes;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.SAXParser;
import javax.xml.parsers.SAXParserFactory;
import java.io.File;
import java.io.FileInputStream;
import java.io.InputStream;
import java.time.Instant;


public class DirectB2SDataExtractor extends DefaultHandler {
  private final static Logger LOG = LoggerFactory.getLogger(DirectB2SDataExtractor.class);

  private DirectB2SData data;

  private String backgroundBase64;
  /**
   * used when the file has no BackglassImage
   */
  private String backgroundOffBase64;
  private String dmdBase64;
  private boolean inDisplays;

  public DirectB2SDataExtractor() {
  }

  public DirectB2SData extractData(@NonNull File directB2S, int emulatorId, String filename) {
    this.data = new DirectB2SData();
    this.backgroundBase64 = null;
    this.backgroundOffBase64 = null;
    this.dmdBase64 = null;
    this.inDisplays = false;

    // the caller provides the name relative to the backglass folder of the emulator
    this.data.setFilename(filename);
    this.data.setFilesize(directB2S.length());
    this.data.setEmulatorId(emulatorId);
    this.data.setModificationDate(Instant.ofEpochMilli(directB2S.lastModified()));
    if (directB2S.exists()) {
      try (InputStream in = new FileInputStream(directB2S)) {
        SAXParser saxParser = newSecureParserFactory().newSAXParser();
        saxParser.parse(in, this);
      } catch (Exception e) {
        String msg = "Failed to parse directB2S '" + directB2S.getAbsolutePath() + "': " + e.getMessage();
        LOG.error(msg);
      }
      if (backgroundBase64 == null && backgroundOffBase64 != null) {
        backgroundBase64 = backgroundOffBase64;
        data.setBackgroundAvailable(true);
      }
    }
    return data;
  }

  /**
   * Backglasses are downloaded from the internet, external entities and DTDs are never resolved
   */
  public static SAXParserFactory newSecureParserFactory() {
    SAXParserFactory factory = SAXParserFactory.newInstance();
    try {
      factory.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      factory.setFeature("http://xml.org/sax/features/external-general-entities", false);
      factory.setFeature("http://xml.org/sax/features/external-parameter-entities", false);
      factory.setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false);
    }
    catch (Exception e) {
      LOG.warn("Cannot harden the XML parser: {}", e.getMessage());
    }
    return factory;
  }

  public String getName() {
    return data!=null? data.getName(): null;
  }

  public String getBackgroundBase64() {
    return backgroundBase64;
  }
  public String getDmdBase64() {
    return dmdBase64;
  }

  @Override
  public void startElement(String uri, String lName, String qName, Attributes attr) {
    switch (qName) {
      case "Name": {
        data.setName(StringUtils.trimToNull(attr.getValue("Value")));
        break;
      }
      case "TableType": {
        data.setTableType(safeGetInt(attr, "Value", data.getTableType()));
        break;
      }
      case "DualBackglass": {
        data.setDualBackglass(safeGetInt(attr, "Value", data.getDualBackglass()));
        break;
      }
      case "B2SDataCount": {
        data.setB2sElements(safeGetInt(attr, "Value", data.getB2sElements()));
        break;
      }
      case "GrillHeight": {
        data.setGrillHeight(safeGetInt(attr, "Value", data.getGrillHeight()));
        /*String smallGrillHeight = attr.getValue("Small");
        if (!StringUtils.isEmpty(smallGrillHeight)) {
          data.setSmallGrillHeight(Integer.parseInt(smallGrillHeight));
        }*/
        break;
      }
      case "Author": {
        data.setAuthor(StringUtils.trimToNull(attr.getValue("Value")));
        break;
      }
      case "Artwork": {
        data.setArtwork(StringUtils.trimToNull(attr.getValue("Value")));
        break;
      }
      case "NumberOfPlayers": {
        data.setNumberOfPlayers(safeGetInt(attr, "Value", data.getNumberOfPlayers()));
        break;
      }
      case "Score": {
        //<Score Parent="DMD" ID="1" ReelType="Dream7LED8" ReelLitColor="255.0.0" ReelDarkColor="15.15.15" 
        //    Glow="1500" Thickness="1000" Shear="6" Digits="7" Spacing="25" DisplayState="0" 
        //    LocX="58" LocY="568" Width="585" Height="70" />
        DirectB2SDataScore score = new DirectB2SDataScore();
        score.setId(attr.getValue("ID"));
        score.setParent(attr.getValue("Parent"));
        score.setX(safeGetInt(attr, "LocX", -1));
        score.setY(safeGetInt(attr, "LocY", -1));
        score.setWidth(safeGetInt(attr, "Width", 0));
        score.setHeight(safeGetInt(attr, "Height", 0));
        score.setNbDigits(safeGetInt(attr, "Digits", 0));
        // O means ON, 1 means OFF
        score.setDisplayState(safeGetInt(attr, "DisplayState", 0));
        data.addScore(score);
        break;
      }
      // <Displays><DMD Target="ScoreView" X=.. /></Displays>, written by the B2S plugin of VPX
      case "Displays": {
        inDisplays = true;
        break;
      }
      case "DMD": {
        if (inDisplays) {
          B2SDmdDisplay display = new B2SDmdDisplay(data.getDmdDisplays(), "ScoreView".equalsIgnoreCase(attr.getValue("Target")),
              safeGetInt(attr, "X", 0), safeGetInt(attr, "Y", 0), safeGetInt(attr, "W", 0), safeGetInt(attr, "H", 0));
          display.setEstimated(attr.getValue(DirectB2SDataUpdater.ATTRIBUTE_ESTIMATED) != null);
          display.setUncertain(DirectB2SDataUpdater.ESTIMATED_UNCERTAIN.equals(attr.getValue(DirectB2SDataUpdater.ATTRIBUTE_ESTIMATED)));
          data.getDmdDisplayList().add(display);
          data.setDmdDisplays(data.getDmdDisplays() + 1);
        }
        break;
      }
      case "Bulb": {
        data.setIlluminations(data.getIlluminations() + 1);
        break;
      }
      // the base64 data is validated when decoded, decoding these big images here twice is too expensive
      case "BackglassImage": {
        String value = attr.getValue("Value");
        backgroundBase64 = StringUtils.isEmpty(value) ? null : value;
        data.setBackgroundAvailable(backgroundBase64 != null);
        break;
      }
      case "BackglassOffImage": {
        String value = attr.getValue("Value");
        backgroundOffBase64 = StringUtils.isEmpty(value) ? null : value;
        break;
      }
      case "DMDImage": {
        String value = attr.getValue("Value");
        dmdBase64 = StringUtils.isEmpty(value) ? null : value;
        data.setDmdImageAvailable(dmdBase64 != null);
        break;
      }

/*
Other elements in XML :  path / from / top (interesting attributes)

      Images / BackglassOffImage (Value)    [alternative to BackglassImage]
      Images / BackglassOnImage (Value)

      DMDType : B2SData.eDMDType.B2SAlwaysOnSecondMonitor, 
        B2SData.eDMDType.B2SAlwaysOnThirdMonitor, B2SData.eDMDType.B2SOnSecondOrThirdMonitor

      Reels / Image
      Reels / Images / Image
      Reels / IlluminatedImages 
      Reels / IlluminatedImages/Set

      Sounds / Sound (name, stream)

      Animations/Animation
*/
    }
  }

  @Override
  public void endElement(String uri, String lName, String qName) {
    if ("Displays".equals(qName)) {
      inDisplays = false;
    }
  }

  private int safeGetInt(Attributes attr, String name, int defaultValue) {
    String v = attr.getValue(name);
    try {
      return StringUtils.isNotEmpty(v) ? Integer.parseInt(v) : defaultValue;
    } 
    catch (Exception e) {
      LOG.warn("Cannot parse integer attribute {}, value {}, ignored error {}", name, v, e.getMessage());
      return defaultValue;
    }
  }

}
