package de.mephisto.vpin.popper;

import de.mephisto.vpin.connectors.assets.TableAsset;
import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

import javax.crypto.BadPaddingException;
import javax.crypto.IllegalBlockSizeException;
import javax.crypto.NoSuchPaddingException;
import java.io.UnsupportedEncodingException;
import java.security.InvalidAlgorithmParameterException;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class SearchTest {

  private final static String KEY = System.getenv("KEY");

  // the live search tests below only run when the environment variable KEY holds the search key

  @Test
  public void testDecode() throws UnsupportedEncodingException, NoSuchPaddingException, NoSuchAlgorithmException, InvalidAlgorithmParameterException, IllegalBlockSizeException, BadPaddingException, InvalidKeyException {
    EncryptDecrypt d = new EncryptDecrypt(EncryptDecrypt.KEY);
    assertTrue(d.decrypt("S7vTc7A79UkHtE+/rY9jZXxNZkB4L9kEwrE470eoKZukcdnCK6nKv6Me7Voj0ZCE").startsWith("http"));
    assertEquals("some text", d.decrypt(d.encrypt("some text")));
  }

  @Test
  public void testUrls() {
    String segment = "abc ' def";
    assertEquals(UrlEncoder.encodeUrlPath(segment), "abc%20%27%20def");
  }

  @Test
  public void testEmpty() throws Exception {
    if (StringUtils.isEmpty(KEY)) {
      return;
    }
    PopperAssetAdapter adapter = new PopperAssetAdapter();
    adapter.setKey(KEY);
    List<TableAsset> search = adapter.search("VisualPinball", "Wheel",  null,"ab");
    assertTrue(search.isEmpty());
  }

  @Test
  public void testUrlEncoding() throws Exception {
    if (StringUtils.isEmpty(KEY)) {
      return;
    }
    PopperAssetAdapter adapter = new PopperAssetAdapter();
    adapter.setKey(KEY);
    List<TableAsset> search = adapter.search("VisualPinball", "Wheel", null, "!\" §$%&/()=?+*~");
    assertTrue(search.isEmpty());
  }
  @Test
  public void testConnection() throws Exception {
    if (StringUtils.isEmpty(KEY)) {
      return;
    }
    PopperAssetAdapter adapter = new PopperAssetAdapter();
    adapter.setKey(KEY);
    assertTrue(adapter.testConnection());
  }

  @Test
  public void testSearch() throws Exception {
    if (StringUtils.isEmpty(KEY)) {
      return;
    }
    PopperAssetAdapter adapter = new PopperAssetAdapter();
    adapter.setKey(KEY);
    List<TableAsset> result = adapter.search("VisualPinball", "Wheel",  null,"Aliens");
    assertFalse(result.isEmpty());

    for (TableAsset tableAsset : result) {
      testAsset(tableAsset);
    }
  }

  private void testAsset(TableAsset asset) {
    if (StringUtils.isEmpty(KEY)) {
      return;
    }
    assertFalse(StringUtils.isEmpty(asset.getUrl()));
    assertFalse(StringUtils.isEmpty(asset.getName()));

    String emulator = asset.getEmulator();
    assertTrue(emulator.equals("VisualPinball") || emulator.equals("FuturePinball")
        || emulator.equals("ZenFX")
        || emulator.equals("PlayLists") || emulator.equals("Playlist") || emulator.equals("Zaccaria"));
    assertFalse(StringUtils.isEmpty(asset.getScreen()));
    assertFalse(StringUtils.isEmpty(asset.getMimeType()));
    assertFalse(StringUtils.isEmpty(asset.getSourceId()));
  }
}
