package de.mephisto.vpin.server.games;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;

@RestController
@RequestMapping(API_SEGMENT + "unpackprogress")
public class UnpackProgressResource {

  @Autowired
  private UnpackProgressInterceptor unpackProgressInterceptor;

  @GetMapping("/{id}")
  public Double getProgress(@PathVariable("id") String id) {
    return unpackProgressInterceptor.getProgress(id);
  }
}
