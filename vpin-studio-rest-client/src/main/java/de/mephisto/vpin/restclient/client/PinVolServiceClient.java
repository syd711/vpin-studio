package de.mephisto.vpin.restclient.client;

import de.mephisto.vpin.restclient.pinvol.PinVolPreferences;
import de.mephisto.vpin.restclient.pinvol.PinVolUpdate;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/*********************************************************************************************************************
 * PinVol
 ********************************************************************************************************************/
public class PinVolServiceClient extends VPinStudioClientService {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());


  private volatile PinVolPreferences pinVolTablePreferences;

  public PinVolServiceClient(VPinStudioClient client) {
    super(client);
  }

  public PinVolPreferences getPinVolTablePreferences() {
    //local variable, because the cache may be cleared by another thread
    PinVolPreferences result = pinVolTablePreferences;
    if (result == null) {
      result = getRestClient().get(API + "pinvol/preferences", PinVolPreferences.class);
      pinVolTablePreferences = result;
    }
    return result;
  }

  public PinVolPreferences save(PinVolUpdate update) throws Exception {
    try {
      pinVolTablePreferences = getRestClient().post(API + "pinvol/save", update, PinVolPreferences.class);
      return getPinVolTablePreferences();
    }
    catch (Exception e) {
      LOG.error("Failed to save pinvol settings: " + e.getMessage(), e);
      throw e;
    }
  }


  public void clearCache() {
    this.pinVolTablePreferences = null;
  }

  public boolean kill() {
    return getRestClient().get(API + "pinvol/kill", Boolean.class);
  }

  public boolean setVolume() {
    return getRestClient().get(API + "pinvol/setvolume", Boolean.class);
  }

  public boolean isRunning() {
    return getRestClient().get(API + "pinvol/running", Boolean.class);
  }

  public boolean restart() {
    return getRestClient().get(API + "pinvol/restart", Boolean.class);
  }

  public boolean isValid() {
    return getRestClient().get(API + "pinvol/valid", Boolean.class);
  }
}
