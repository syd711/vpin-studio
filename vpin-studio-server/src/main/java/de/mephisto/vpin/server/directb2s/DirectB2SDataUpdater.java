package de.mephisto.vpin.server.directb2s;

import java.awt.Rectangle;
import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.xml.parsers.SAXParser;
import javax.xml.transform.Result;
import javax.xml.transform.Source;
import javax.xml.transform.TransformerFactory;
import javax.xml.transform.sax.SAXSource;
import javax.xml.transform.stream.StreamResult;

import de.mephisto.vpin.commons.utils.AtomicFileWriter;
import de.mephisto.vpin.restclient.directb2s.B2SDmdDisplay;

import org.jspecify.annotations.Nullable;
import org.xml.sax.Attributes;
import org.xml.sax.InputSource;
import org.xml.sax.SAXException;
import org.xml.sax.XMLFilter;
import org.xml.sax.XMLReader;
import org.xml.sax.helpers.AttributesImpl;
import org.xml.sax.helpers.DefaultHandler;
import org.xml.sax.helpers.XMLFilterImpl;

public class DirectB2SDataUpdater extends DefaultHandler {

  /**
   * Marks a DMD whose position was not or not clearly detected, see {@link B2SDmdDisplay#isEstimated()}. VPX ignores the attribute, its
   * editor removes it when the DMDs are saved there.
   */
  static final String ATTRIBUTE_ESTIMATED = "StudioEstimated";
  static final String ESTIMATED_CENTERED = "centered";
  static final String ESTIMATED_UNCERTAIN = "uncertain";

  public void updateDmdImage(File directB2SFile, String filename, String dmdBase64, boolean backupOrigin) throws Exception {
    updateDmdImage(directB2SFile, filename, dmdBase64, null, backupOrigin);
  }

  /**
   * @param displays the DMDs of the B2S plugin that fit to the new image, see {@link #updateDmdDisplays}, null to keep them
   */
  public void updateDmdImage(File directB2SFile, String filename, String dmdBase64, @Nullable List<B2SDmdDisplay> displays,
                             boolean backupOrigin) throws Exception {

    XMLFilterImpl filter = new XMLFilterImpl() {
      /** wether Images tag is present or not */
      private boolean found = false;
      /** as Images tag can be in DirectB2SData/Reels or under DirectB2SData directly, need a depth for differentiation */
      private int depth = 0;

      @Override
      public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {
        depth++;
        if (qName.equals("DMDType")) {
          AttributesImpl newAtts = new AttributesImpl(atts);
          setAttribute(newAtts, "Value", dmdBase64 != null ? "4" : "1");
          super.startElement(uri, localName, qName, newAtts);
        }
        else if (qName.equals("DMDImage")) {
            found = true;
            if (dmdBase64 != null) {
              AttributesImpl newAtts = new AttributesImpl(atts);
              setAttribute(newAtts, "Value", dmdBase64);
              setAttribute(newAtts, "FileName", filename);
              super.startElement(uri, localName, qName, newAtts);
            }
            // base64 image is null, the DMDImage tag is skipped, equivalent to remove the image
          }
          else {
            // any other tag, generate as identiy
            super.startElement(uri, localName, qName, atts);
          }
      }

      @Override
      public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
        depth--;

        // skip generation of DMDImage in case it was there but image must be removed
        if (qName.equals("DMDImage") && dmdBase64 == null) {
          return;
        }

        // add missing B2SData just before closing the Images tag in case it was not discovered before
        if ("Images".equals(qName) && depth == 1 && !found && dmdBase64 != null) {
          AttributesImpl newAtts = new AttributesImpl();
          setAttribute(newAtts, "Value", dmdBase64);
          setAttribute(newAtts, "FileName", filename);
          
          super.startElement("", "DMDImage", "DMDImage", newAtts);
          super.endElement("", "DMDImage", "DMDImage");
        }

        super.endElement(namespaceURI, localName, qName);
      }
    };

    // Now update the backglass
    if (displays != null) {
      updateBackglass(directB2SFile, backupOrigin, createDisplaysFilter(displays), filter);
    }
    else {
      updateBackglass(directB2SFile, filter, backupOrigin);
    }
  }

  //------------------------------------

  /**
   * The root element of a backglass file
   */
  private static final String ROOT = "DirectB2SData";

  /**
   * Adds a DMD on the score view to the backglass, as the B2S plugin of VPX 10.9 does when the DMD is added in its
   * in-game editor: a {@code <DMD>} child of the {@code <Displays>} element of the root (created if missing, other
   * B2S tools ignore it), see vpinball {@code plugins/b2s/B2SServer.cpp WriteDisplays}. Existing DMD displays are kept.
   *
   * @param area the DMD area on the DMD image, in image pixels from the top left
   */
  public void addScoreViewDmdDisplay(File directB2SFile, Rectangle area, @Nullable String estimated, boolean backupOrigin) throws Exception {
    XMLFilterImpl filter = new XMLFilterImpl() {
      private int depth = 0;
      private boolean displaysFound = false;

      @Override
      public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {
        depth++;
        if (depth == 2 && "Displays".equals(qName)) {
          displaysFound = true;
        }
        super.startElement(uri, localName, qName, atts);
      }

      @Override
      public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
        depth--;
        if (depth == 1 && "Displays".equals(qName)) {
          writeDmd();
        }
        else if (depth == 0 && ROOT.equals(qName) && !displaysFound) {
          super.startElement("", "Displays", "Displays", new AttributesImpl());
          writeDmd();
          super.endElement("", "Displays", "Displays");
        }
        super.endElement(namespaceURI, localName, qName);
      }

      private void writeDmd() throws SAXException {
        AttributesImpl atts = new AttributesImpl();
        setAttribute(atts, "Target", "ScoreView");
        setAttribute(atts, "X", String.valueOf(area.x));
        setAttribute(atts, "Y", String.valueOf(area.y));
        setAttribute(atts, "W", String.valueOf(area.width));
        setAttribute(atts, "H", String.valueOf(area.height));
        // the default of a DMD added in the plugin editor
        setAttribute(atts, "GlassRoughness", "0.1");
        if (estimated != null) {
          setAttribute(atts, ATTRIBUTE_ESTIMATED, estimated);
        }
        super.startElement("", "DMD", "DMD", atts);
        super.endElement("", "DMD", "DMD");
      }
    };
    updateBackglass(directB2SFile, filter, backupOrigin);
  }

  /**
   * Writes the position of the DMDs of the B2S plugin of VPX 10.9. The other attributes and children of an existing
   * {@code <DMD>} (style, tint, glass, …, set in the editor of the plugin) are kept. Existing DMDs that are not in the
   * list are removed, the ones with the index {@link B2SDmdDisplay#NEW} are added.
   */
  public void updateDmdDisplays(File directB2SFile, List<B2SDmdDisplay> displays, boolean backupOrigin) throws Exception {
    updateBackglass(directB2SFile, createDisplaysFilter(displays), backupOrigin);
  }

  private XMLFilterImpl createDisplaysFilter(List<B2SDmdDisplay> displays) {
    Map<Integer, B2SDmdDisplay> existing = new HashMap<>();
    List<B2SDmdDisplay> added = new ArrayList<>();
    for (B2SDmdDisplay display : displays) {
      if (display.getIndex() == B2SDmdDisplay.NEW) {
        added.add(display);
      }
      else {
        existing.put(display.getIndex(), display);
      }
    }

    return new XMLFilterImpl() {
      private int depth = 0;
      private int index = 0;
      private boolean inDisplays = false;
      private boolean addedWritten = false;
      /** the depth of the removed DMD element, its content is skipped */
      private int skipDepth = -1;

      @Override
      public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {
        depth++;
        if (skipDepth >= 0) {
          return;
        }
        if ("Displays".equals(qName)) {
          inDisplays = true;
        }
        else if (inDisplays && "DMD".equals(qName)) {
          B2SDmdDisplay display = existing.get(index++);
          if (display == null) {
            skipDepth = depth;
            return;
          }
          AttributesImpl newAtts = new AttributesImpl(atts);
          setPosition(newAtts, display);
          super.startElement(uri, localName, qName, newAtts);
          return;
        }
        super.startElement(uri, localName, qName, atts);
      }

      @Override
      public void characters(char[] ch, int start, int length) throws SAXException {
        if (skipDepth < 0) {
          super.characters(ch, start, length);
        }
      }

      @Override
      public void endElement(String namespaceURI, String localName, String qName) throws SAXException {
        depth--;
        if (skipDepth >= 0) {
          if (depth < skipDepth) {
            skipDepth = -1;
          }
          return;
        }
        if ("Displays".equals(qName)) {
          inDisplays = false;
          if (depth == 1) {
            writeAdded();
          }
        }
        else if (depth == 0 && ROOT.equals(qName) && !addedWritten && !added.isEmpty()) {
          super.startElement("", "Displays", "Displays", new AttributesImpl());
          writeAdded();
          super.endElement("", "Displays", "Displays");
        }
        super.endElement(namespaceURI, localName, qName);
      }

      private void writeAdded() throws SAXException {
        if (addedWritten) {
          return;
        }
        addedWritten = true;
        for (B2SDmdDisplay display : added) {
          AttributesImpl atts = new AttributesImpl();
          setPosition(atts, display);
          // the default of a DMD added in the plugin editor
          setAttribute(atts, "GlassRoughness", "0.1");
          super.startElement("", "DMD", "DMD", atts);
          super.endElement("", "DMD", "DMD");
        }
      }

      private void setPosition(AttributesImpl atts, B2SDmdDisplay display) {
        setAttribute(atts, "Target", display.isScoreView() ? "ScoreView" : "Backglass");
        setAttribute(atts, "X", String.valueOf(display.getX()));
        setAttribute(atts, "Y", String.valueOf(display.getY()));
        setAttribute(atts, "W", String.valueOf(display.getWidth()));
        setAttribute(atts, "H", String.valueOf(display.getHeight()));
        if (display.isEstimated()) {
          setAttribute(atts, ATTRIBUTE_ESTIMATED, display.isUncertain() ? ESTIMATED_UNCERTAIN : ESTIMATED_CENTERED);
        }
        else if (atts.getIndex(ATTRIBUTE_ESTIMATED) >= 0) {
          atts.removeAttribute(atts.getIndex(ATTRIBUTE_ESTIMATED));
        }
      }
    };
  }

  //------------------------------------

  public void upddateScoresDisplayState(File directB2SFile, boolean disable, boolean backupOrigin) throws Exception {
    XMLFilterImpl filter = new XMLFilterImpl() {

      @Override
      public void startElement(String uri, String localName, String qName, Attributes atts) throws SAXException {

        //<Score Parent="DMD" ID="1" ReelType="Dream7LED8" ReelLitColor="255.0.0" ReelDarkColor="15.15.15" 
        //    Glow="1500" Thickness="1000" Shear="6" Digits="7" Spacing="25" DisplayState="0" 
        //    LocX="58" LocY="568" Width="585" Height="70" />

        if (qName.equals("Score")) {
          AttributesImpl newAtts = new AttributesImpl(atts);
          // activate, so set scores display back 
          if (disable) {
            String displayState = getAttribute(newAtts, "DisplayState");
            // is score ON ? 
            if ("0".equals(displayState)) {
              // backup old state and disable it (STATE=1)
              setAttribute(newAtts, "_DisplayState", displayState);
              setAttribute(newAtts, "DisplayState", "1"); 
            }
          }
          else {
            // get backup score
            String _displayState = getAttribute(newAtts, "_DisplayState");
            if (_displayState != null) {
              // restore old state if was backup
              setAttribute(newAtts, "DisplayState", _displayState);
              removeAttribute(newAtts, "_DisplayState");
            }
          }
          super.startElement(uri, localName, qName, newAtts);
        }
        else {
          // any other tag, generate as identiy
          super.startElement(uri, localName, qName, atts);
        }
      }
    };

    updateBackglass(directB2SFile, filter, backupOrigin);
  }

  //------------------------------------

  /**
   * @return the original of a backglass that has been changed with a backup, may not exist
   */
  public static File getBackupFile(File directB2SFile) {
    return new File(directB2SFile.getAbsolutePath() + ".backup");
  }

  protected void updateBackglass(File directB2SFile, XMLFilter filter, boolean backupOrigin) throws Exception {
    updateBackglass(directB2SFile, backupOrigin, filter);
  }

  /**
   * @param filters applied in the given order, in one step
   */
  private void updateBackglass(File directB2SFile, boolean backupOrigin, XMLFilter... filters) throws Exception {

    File destination = new File(directB2SFile.getAbsolutePath() + ".tmp");

    // streams, not readers: the parser honors the encoding declared in the file and the transformer writes the declared one
    try (InputStream in = new BufferedInputStream(new FileInputStream(directB2SFile))) {
      try (OutputStream out = new BufferedOutputStream(new FileOutputStream(destination))) {
        SAXParser saxParser = DirectB2SDataExtractor.newSecureParserFactory().newSAXParser();
        XMLReader xmlreader = saxParser.getXMLReader();
        for (XMLFilter filter : filters) {
          filter.setParent(xmlreader);
          xmlreader = filter;
        }
        Source src = new SAXSource(xmlreader, new InputSource(in));
        Result res = new StreamResult(out);
        TransformerFactory.newInstance().newTransformer().transform(src, res);
      }
    }
    catch (Exception e) {
      // error so simply delete temp file that is possibly corrupted
      destination.delete();
      throw e;
    }
    // here everything done, so switch files
    if (backupOrigin) {
      File backup = getBackupFile(directB2SFile);
      try {
        Files.move(directB2SFile.toPath(), backup.toPath(), StandardCopyOption.REPLACE_EXISTING);
      }
      catch (IOException e) {
        destination.delete();
        throw new IOException("Cannot rename " + directB2SFile + " to backup, update aborted: " + e.getMessage(), e);
      }
      if (!destination.renameTo(directB2SFile)) {
        // original is now at backup — try to restore it before throwing
        backup.renameTo(directB2SFile);
        throw new IOException("Cannot rename temp file to " + directB2SFile + ", restored from backup");
      }
    }
    else {
      // replace in one step, the original is kept if the file cannot be replaced (e.g. locked by the B2S server)
      try {
        AtomicFileWriter.replace(destination, directB2SFile);
      }
      catch (IOException e) {
        throw new IOException("Cannot replace " + directB2SFile + ", update aborted: " + e.getMessage(), e);
      }
    }
  }

  private String getAttribute(AttributesImpl newAtts, String name) {
    return getAttribute(newAtts, name, null);
  }
  private String getAttribute(AttributesImpl newAtts, String name, String defaultValue) {
    int idx = newAtts.getIndex(name);
    if (idx >= 0) {
      return newAtts.getValue(idx);
    }
    else {
      return defaultValue;
    }
  }

  private void setAttribute(AttributesImpl newAtts, String name, String value) {
    int idx = newAtts.getIndex(name);
    if (idx >= 0) {
      newAtts.setValue(idx, value);
    }
    else {
      newAtts.addAttribute("", "", name, "String", value);
    }
  }

  private void removeAttribute(AttributesImpl newAtts, String name) {
    int idx = newAtts.getIndex(name);
    if (idx >= 0) {
      newAtts.removeAttribute(idx);
    }
  }
}
