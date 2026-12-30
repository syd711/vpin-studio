package de.mephisto.vpin.restclient.vpmu;

import de.mephisto.vpin.restclient.client.VPinStudioClient;
import de.mephisto.vpin.restclient.client.VPinStudioClientService;
import de.mephisto.vpin.restclient.games.descriptors.JobDescriptor;

/*********************************************************************************************************************
 * VPMU
 ********************************************************************************************************************/
public class VpmuServiceClient extends VPinStudioClientService {

  public VpmuServiceClient(VPinStudioClient client) {
    super(client);
  }

  public VpmuRomInfo getRomInfo(int gameId) {
    return getRestClient().get(API + "vpmu/" + gameId, VpmuRomInfo.class);
  }

  public JobDescriptor createRom(int gameId, VpmuRomOptions options) throws Exception {
    return getRestClient().post(API + "vpmu/" + gameId, options, JobDescriptor.class);
  }
}
