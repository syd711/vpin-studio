package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.restclient.PreferenceNames;
import de.mephisto.vpin.server.preferences.PreferencesService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@ExtendWith(MockitoExtension.class)
public class OriginalAvatarTest {
  private static final String URL = "/api/v1/assets/avatar/original";

  @Mock
  private PreferencesService preferencesService;

  @InjectMocks
  private AssetService assetService;

  private MockMvc mvc;

  @BeforeEach
  public void setUp() {
    AssetsResource resource = new AssetsResource();
    ReflectionTestUtils.setField(resource, "assetService", assetService);
    mvc = MockMvcBuilders.standaloneSetup(resource).build();
  }

  @Test
  public void testStoredImageIsReturnedUnchanged() throws Exception {
    byte[] data = {1, 2, 3};
    Asset asset = new Asset();
    asset.setData(data);
    when(preferencesService.getPreferenceValue(PreferenceNames.AVATAR)).thenReturn(asset);

    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(header().string("Cache-Control", "no-store"))
        .andExpect(content().bytes(data));
  }

  @Test
  public void testNoAvatar() throws Exception {
    when(preferencesService.getPreferenceValue(PreferenceNames.AVATAR)).thenReturn(null);
    mvc.perform(get(URL)).andExpect(status().isNotFound());
  }
}
