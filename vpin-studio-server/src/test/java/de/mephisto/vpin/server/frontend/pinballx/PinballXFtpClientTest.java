package de.mephisto.vpin.server.frontend.pinballx;

import de.mephisto.vpin.connectors.assets.TableAsset;
import org.apache.commons.net.ftp.FTPClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

public class PinballXFtpClientTest {

  private PinballXFtpClient client;

  @BeforeEach
  void setUp() {
    client = new PinballXFtpClient();
  }

  @Test
  void configure_setsHostPortAndRootFolder() {
    client.configure("192.168.1.100", 21, "/media");

    assertEquals("192.168.1.100", client.host);
    assertEquals(21, client.port);
    assertEquals("/media", client.rootfolder);
  }

  @Test
  void configureCredentials_setsUserAndPassword() {
    client.configureCredentials("admin", "secret");

    assertEquals("admin", client.user);
    assertEquals("secret", client.pwd);
  }

  @Test
  void configure_allowsHostOverride() {
    client.configure("host1", 2121, "/root1");
    client.configure("host2", 22, "/root2");

    assertEquals("host2", client.host);
    assertEquals(22, client.port);
    assertEquals("/root2", client.rootfolder);
  }

  @Test
  void testConnection_returnsFalse_whenNotConnected() {
    client.configure("nonexistent.local", 21, "/");
    client.configureCredentials("user", "pass");
    client.usePassiveMode = true;

    // Should not throw; just return false when host is unreachable
    boolean result = client.testConnection();
    assertFalse(result);
  }

  // ---- writeFtpAsset ----

  private PinballXFtpClient clientWith(FTPClient ftp) {
    PinballXFtpClient ftpClient = new PinballXFtpClient() {
      @Override
      protected FTPClient open() {
        return ftp;
      }
    };
    ftpClient.configure("host", 21, "/root");
    return ftpClient;
  }

  private static TableAsset ftpAsset(long length) {
    TableAsset asset = new TableAsset();
    asset.setUrl("/Table%20Image%2Fasset.png");
    asset.setLength(length);
    return asset;
  }

  @Test
  void writeFtpAsset_complete_reportsProgressWithServerSize() throws Exception {
    FTPClient ftp = mock(FTPClient.class);
    when(ftp.getSize("asset.png")).thenReturn("100");
    when(ftp.retrieveFileStream("asset.png")).thenReturn(new ByteArrayInputStream(new byte[100]));
    when(ftp.completePendingCommand()).thenReturn(true);

    List<long[]> updates = new ArrayList<>();
    ByteArrayOutputStream out = new ByteArrayOutputStream();
    clientWith(ftp).writeFtpAsset(out, ftpAsset(-1), -1, -1, (written, total) -> updates.add(new long[]{written, total}));

    assertEquals(100, out.size());
    assertEquals(100, updates.getLast()[0]);
    assertEquals(100, updates.getLast()[1]);
  }

  @Test
  void writeFtpAsset_transferFailed_throws() throws Exception {
    FTPClient ftp = mock(FTPClient.class);
    when(ftp.retrieveFileStream("asset.png")).thenReturn(new ByteArrayInputStream(new byte[100]));
    when(ftp.completePendingCommand()).thenReturn(false);
    when(ftp.getReplyString()).thenReturn("426 Connection closed; transfer aborted.");

    IOException e = assertThrows(IOException.class, () -> clientWith(ftp).writeFtpAsset(new ByteArrayOutputStream(), ftpAsset(100), -1, -1, null));
    assertTrue(e.getMessage().contains("426"));
  }

  @Test
  void writeFtpAsset_shorterThanSize_throws() throws Exception {
    FTPClient ftp = mock(FTPClient.class);
    when(ftp.retrieveFileStream("asset.png")).thenReturn(new ByteArrayInputStream(new byte[60]));
    when(ftp.completePendingCommand()).thenReturn(true);

    IOException e = assertThrows(IOException.class, () -> clientWith(ftp).writeFtpAsset(new ByteArrayOutputStream(), ftpAsset(100), -1, -1, null));
    assertTrue(e.getMessage().contains("60 of 100"));
  }

  @Test
  void writeFtpAsset_missingFile_throws() throws Exception {
    FTPClient ftp = mock(FTPClient.class);
    when(ftp.retrieveFileStream(anyString())).thenReturn(null);
    when(ftp.getReplyString()).thenReturn("550 File not found");

    IOException e = assertThrows(IOException.class, () -> clientWith(ftp).writeFtpAsset(new ByteArrayOutputStream(), ftpAsset(100), -1, -1, null));
    assertTrue(e.getMessage().contains("550"));
  }
}
