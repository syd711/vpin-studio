package de.mephisto.vpin.server.directb2s;

import de.mephisto.vpin.restclient.directb2s.DirectB2STableSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2ServerSettings;
import de.mephisto.vpin.restclient.directb2s.DirectB2sConstants;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import org.apache.commons.configuration2.Configuration;
import org.apache.commons.configuration2.INIConfiguration;
import org.springframework.util.StringUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.NamedNodeMap;
import org.w3c.dom.Node;
import org.w3c.dom.NodeList;
import org.xml.sax.helpers.DefaultHandler;

import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilder;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.File;
import java.io.FileReader;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public class B2STableSettingsParser extends DefaultHandler {
  private final static Logger LOG = LoggerFactory.getLogger(B2STableSettingsParser.class);

  private final static String[] B2S_TABLE_PROPERTIES = {
    "HideGrill", "HideB2SDMD", "HideB2SBackglass", "HideDMD", 
    "LampsSkipFrames", "SolenoidsSkipFrames", "GIStringsSkipFrames", "LEDsSkipFrames",
    "UsedLEDType", "IsGlowBulbOn", "GlowIndex", "StartAsEXE", "StartBackground",
    "DualMode", "DisableFuzzyMatching", "FormToBack", "FormToFront"
  };

  private final static String[] B2S_SERVER_PROPERTIES = {
    "Plugins" /* standalone alias */, "ArePluginsOn", "DefaultStartMode", "ShowStartupError"
  };

  private DirectB2ServerSettings serverSettings;

  private Map<String, DirectB2STableSettings> tableSettings = new ConcurrentHashMap<>(); 

  public B2STableSettingsParser() {
  }

  //---------------------------------------

  public void parseSettingsXml(@NonNull File backglassServerFolder, @NonNull File xmlFile) {
    try {
      DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
      dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);

      DocumentBuilder db = dbf.newDocumentBuilder();
      Document doc = db.parse(xmlFile);

      Element root = doc.getDocumentElement();
      root.normalize();

      serverSettings = new DirectB2ServerSettings();
      serverSettings.setBackglassServerFolder(backglassServerFolder.getAbsolutePath());
      serverSettings.setB2STableSettingsFile(xmlFile.getAbsolutePath());

      parse(root, serverSettings, (s, name, value) -> setServerValue(s, name, value));

      NodeList list = root.getChildNodes();
      for (int temp = 0; temp < list.getLength(); temp++) {
        Node romElement = list.item(temp);
        if (romElement.getNodeType() == Node.ELEMENT_NODE && romElement.hasChildNodes()) {
          Element element = (Element) romElement;

          DirectB2STableSettings settings = new DirectB2STableSettings();
          boolean hasChild = parse(element, settings, (s, name, value) -> setTableValue(s, name, value));
          // if the node does not have child, it is not a table entry so skip it
          if (hasChild) {
            settings.setRom(element.getTagName());
            tableSettings.put(element.getTagName(), settings);
          }
        }
      }
      
      LOG.info("Finished parsing of {}", xmlFile.getAbsolutePath());
    } catch (Exception e) {
      String msg = "Failed to parse B2STableSettings file '" + xmlFile.getAbsolutePath() + "': " + e.getMessage();
      LOG.error(msg, e);
    }
  }

  /**
   * Reads the animation slow downs of a table entry of the B2STableSettings.xml
   * ({@code <Animations><AllAnimations SlowDown="2"/><Animation Name="..." SlowDown="3"/></Animations>}) as values of the
   * B2S plugin of VPX 10.9: {@code AllAnimationSlowDown} (1-100) and {@code AnimationSlowDowns}
   * ({@code name=factor;...}). Factors of 1 or less are no slow down and left out.
   *
   * @param tableName the element name of the table entry, the ROM name, compared case-insensitively
   * @return the values by key, empty if there are none
   */
  @NonNull
  public static Map<String, String> readAnimationSlowDowns(@NonNull File xmlFile, @NonNull String tableName) {
    Map<String, String> values = new LinkedHashMap<>();
    if (!xmlFile.isFile()) {
      return values;
    }
    try {
      DocumentBuilderFactory dbf = DocumentBuilderFactory.newInstance();
      dbf.setFeature(XMLConstants.FEATURE_SECURE_PROCESSING, true);
      Element root = dbf.newDocumentBuilder().parse(xmlFile).getDocumentElement();
      Element entry = childElement(root, tableName);
      Element animations = entry != null ? childElement(entry, "Animations") : null;
      if (animations == null) {
        return values;
      }
      List<String> slowDowns = new ArrayList<>();
      NodeList children = animations.getChildNodes();
      for (int i = 0; i < children.getLength(); i++) {
        if (!(children.item(i) instanceof Element animation)) {
          continue;
        }
        int slowDown = parseSlowDown(attribute(animation, "SlowDown"));
        if (slowDown <= 1) {
          continue;
        }
        if (animation.getTagName().equalsIgnoreCase("AllAnimations")) {
          values.put(B2SPluginSettings.ALL_ANIMATION_SLOW_DOWN, String.valueOf(Math.min(slowDown, 100)));
        }
        else if (animation.getTagName().equalsIgnoreCase("Animation")) {
          String name = attribute(animation, "Name");
          if (name != null && !name.isBlank()) {
            slowDowns.add(name.trim() + "=" + slowDown);
          }
        }
      }
      if (!slowDowns.isEmpty()) {
        values.put(B2SPluginSettings.ANIMATION_SLOW_DOWNS, String.join(";", slowDowns));
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read the animations of {} from {}: {}", tableName, xmlFile.getAbsolutePath(), e.getMessage());
    }
    return values;
  }

  @Nullable
  private static Element childElement(@NonNull Element parent, @NonNull String name) {
    NodeList children = parent.getChildNodes();
    for (int i = 0; i < children.getLength(); i++) {
      if (children.item(i) instanceof Element child && child.getTagName().equalsIgnoreCase(name)) {
        return child;
      }
    }
    return null;
  }

  @Nullable
  private static String attribute(@NonNull Element element, @NonNull String name) {
    NamedNodeMap attributes = element.getAttributes();
    for (int i = 0; i < attributes.getLength(); i++) {
      if (attributes.item(i).getNodeName().equalsIgnoreCase(name)) {
        return attributes.item(i).getNodeValue();
      }
    }
    return null;
  }

  private static int parseSlowDown(@Nullable String value) {
    try {
      return value != null ? Integer.parseInt(value.trim()) : 0;
    }
    catch (NumberFormatException e) {
      return 0;
    }
  }

  private <T> boolean parse(Element element, T settings, SettingsSetter<T> setter) {
    NodeList childNodes = element.getChildNodes();
    boolean hasChild = false;
    for (int i = 0; i < childNodes.getLength(); i++) {
      Node settingsNode = childNodes.item(i);
      if (settingsNode.getNodeType() == Node.ELEMENT_NODE) {
        String name = settingsNode.getNodeName();
        String value = settingsNode.getTextContent().trim();
        try {
          setter.setValue(settings, name, value);
        }
        catch (NumberFormatException e) {
          // one bad value must not prevent the parsing of the other settings and tables
          LOG.warn("Ignored invalid B2S setting {}/{} = \"{}\"", element.getNodeName(), name, value);
        }
        hasChild = true;
      }
    }
    return hasChild;
  }

  //---------------------------------------

  public DirectB2ServerSettings parseServerSettingsIni(File iniFile) {
    return parseSettingsIni(new DirectB2ServerSettings(), iniFile, true);
  }

  public DirectB2STableSettings parseTableSettingsIni(File iniFile, String rom) {
    DirectB2STableSettings settings = parseSettingsIni(new DirectB2STableSettings(), iniFile, false);
    settings.setRom(rom);
    return settings;
  }

  private <T extends DirectB2STableSettings> T parseSettingsIni(T settings, File iniFile, boolean server) {
    try (FileReader fileReader = new FileReader(iniFile)) {
      INIConfiguration iniConfiguration = new INIConfiguration();
      iniConfiguration.setCommentLeadingCharsUsedInInput(";");
      iniConfiguration.setSeparatorUsedInOutput("=");
      iniConfiguration.setSeparatorUsedInInput("=");
      iniConfiguration.read(fileReader);
      LOG.info("loaded ini file {}", iniFile.getAbsolutePath());

      Configuration standalone = iniConfiguration.getSection("Standalone");
      if (!standalone.isEmpty()) {
        for (String prop : B2S_TABLE_PROPERTIES) {
          if(standalone.containsKey("B2S" + prop)) {
            String value = standalone.getString("B2S" + prop);
            if (StringUtils.hasText(value)) {
              try {
                setTableValue(settings, prop, value);
              }
              catch (NumberFormatException e) {
                LOG.warn("Ignored invalid B2S setting B2S{} = \"{}\" in {}", prop, value, iniFile.getAbsolutePath());
              }
            }
          }
        }
        if (server) {
          for (String prop : B2S_SERVER_PROPERTIES) {
            if(standalone.containsKey("B2S" + prop)) {
              String value = standalone.getString("B2S" + prop);
              if (StringUtils.hasText(value)) {
                try {
                  setServerValue((DirectB2ServerSettings) settings, prop, value);
                }
                catch (NumberFormatException e) {
                  LOG.warn("Ignored invalid B2S setting B2S{} = \"{}\" in {}", prop, value, iniFile.getAbsolutePath());
                }
              }
            }
          }
        }
        // 0 to hide all the B2S windows (grill, DMD frame, backglass), 1 to show them according to the other settings
        if(standalone.containsKey("B2SWindows")) {
          String value = standalone.getString("B2SWindows");
          if ("0".equals(value)) {
            settings.setHideB2SBackglass(true);
            settings.setHideB2SDMD(true);
            settings.setHideGrillBoolean(true);
          }
        }
      }
    }
    catch (Exception e) {
      LOG.error("Failed to read ini file: {}", e.getMessage(), e);
    }
    return settings;
  }

  //---------------------------------------

  @Nullable
  public DirectB2ServerSettings getServerSettings() {
    return serverSettings;
  }

  public Map<String, DirectB2STableSettings> getTableSettings() {
    return tableSettings;
  }

  @Nullable
  public DirectB2STableSettings getEntry(String rom) {
    if (rom!=null) {
      // one table has space in rom, but tagnames cannot have spaces
      rom = StringUtils.trimAllWhitespace(rom);
      return tableSettings.get(rom);
    }
    return null;
  }

  //---------------------------------------

  private void setServerValue(DirectB2ServerSettings settings, String qName, String value) {
    switch (qName) {
      case "Plugins":
      case "ArePluginsOn": {
        settings.setPluginsOn(Integer.parseInt(value) == 1);
        break;
      }
      case "DefaultStartMode": {
        int defaultStartMode = DirectB2ServerSettings.EXE_START_MODE;
        try {
          defaultStartMode = Integer.parseInt(value);
        } catch (Exception e) {
          LOG.error("Failed to read start mode (using EXE as default): {}", e.getMessage());
        }
        settings.setDefaultStartMode(defaultStartMode);
        break;
      }
      case "ShowStartupError": {
        settings.setShowStartupError(Integer.parseInt(value) == 1);
        break;
      }
      default: {
        setTableValue(settings, qName, value);
      }
    }
  }

  private void setTableValue(DirectB2STableSettings settings, String qName, String value) {
    switch (qName) {
      case "HideGrill": {
        settings.setHideGrill(Integer.parseInt(value));
        break;
      }
      case "HideB2SDMD": {
        settings.setHideB2SDMD(Integer.parseInt(value) == 1);
        break;
      }
      case "HideB2SBackglass": {
        settings.setHideB2SBackglass(Integer.parseInt(value) == 1);
        break;
      }
      case "HideDMD": {
        settings.setHideDMD(Integer.parseInt(value));
        break;
      }
      case "LampsSkipFrames": {
        settings.setLampsSkipFrames(Integer.parseInt(value));
        break;
      }
      case "SolenoidsSkipFrames": {
        settings.setSolenoidsSkipFrames(Integer.parseInt(value));
        break;
      }
      case "GIStringsSkipFrames": {
        settings.setGiStringsSkipFrames(Integer.parseInt(value));
        break;
      }
      case "LEDsSkipFrames": {
        settings.setLedsSkipFrames(Integer.parseInt(value));
        break;
      }
      case "UsedLEDType": {
        settings.setUsedLEDType(Integer.parseInt(value));
        break;
      }
      case "IsGlowBulbOn": {
        settings.setGlowBulbOn(Integer.parseInt(value) == 1);
        break;
      }
      case "GlowIndex": {
        settings.setGlowIndex(Integer.parseInt(value));
        break;
      }
      case "StartAsEXE": {
        try {
          int startAsExe = !StringUtils.hasText(value) ? 2 : Integer.parseInt(value);
          settings.setStartAsEXE(startAsExe);
        }
        catch (Exception e) {
          //ignore
        }
        break;
      }
      case "StartBackground": {
        // background is a boolean encoded as int so i is on, which is inverse from visiblity settings
        // absence of settings means standard which is the predfined value for this field
        settings.setStartBackground("1".equals(value) ? 0 : 1);
        break;
      }
      case "DualMode": {
        settings.setDualMode(Integer.parseInt(value));
        break;
      }
      case "DisableFuzzyMatching": {
        settings.setDisableFuzzyMatching(Integer.parseInt(value) == 1);
        break;
      }
      case "FormToFront": {
        // if formToBack=1 and formToFront=1 =>keep formToBack
        if (settings.getFormToPosition() != DirectB2sConstants.FORM_TO_BACK) {
          if (Integer.parseInt(value) == 1) {
            settings.setFormToPosition(DirectB2sConstants.FORM_TO_FRONT);
          }
          else if (Integer.parseInt(value) == 0) {
            settings.setFormToPosition(DirectB2sConstants.FORM_TO_STANDARD);
          }
        }
        break;
      }
      case "FormToBack": {
        if (Integer.parseInt(value) == 1) {
          settings.setFormToPosition(DirectB2sConstants.FORM_TO_BACK);
        }
        break;
      }
      case "FormNoFocus": {
        settings.setFormNoFocus(Integer.parseInt(value) == 1);
        break;
      }
    }
  }

  @FunctionalInterface
  private static interface SettingsSetter<T> {
    void setValue(T settings, String qName, String value);
  }
}
