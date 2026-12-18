package de.mephisto.vpin.connectors.mania;

import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.HttpComponentsClientHttpRequestFactory;


abstract public class VPinManiaClientService {
  public final static String API = "api/";

  private final VPinManiaClient client;

  public VPinManiaClientService(VPinManiaClient client) {
    this.client = client;
  }

  public RestClient getRestClient() {
    return client.getRestClient();
  }

    protected RestTemplate createUploadTemplate() {
        HttpComponentsClientHttpRequestFactory rf = new HttpComponentsClientHttpRequestFactory();
        return new RestTemplate(rf);
    }
}
