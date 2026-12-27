package de.mephisto.vpin.server.assets;

import de.mephisto.vpin.commons.utils.media.HlsVideoStream;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.io.File;

import static de.mephisto.vpin.server.VPinStudioServer.API_SEGMENT;
import static org.springframework.http.HttpStatus.BAD_REQUEST;
import static org.springframework.http.HttpStatus.NOT_FOUND;

/**
 * Provides the videos of this server as HLS stream for clients without ffmpeg, see {@link HlsVideoStream}.
 */
@RestController
@RequestMapping(API_SEGMENT + "videostream")
public class VideoStreamResource {

  /**
   * @param path the encoded url path of a video of this server, other urls are not supported
   * @return the name of the stream
   */
  @GetMapping(produces = MediaType.TEXT_PLAIN_VALUE)
  public String create(HttpServletRequest request, @RequestParam("path") String path,
                       @RequestParam(value = "reuse", defaultValue = "false") boolean reuse) {
    if (!HlsVideoStream.isStudioPath(path)) {
      throw new ResponseStatusException(BAD_REQUEST);
    }
    String name = HlsVideoStream.createStream("http://127.0.0.1:" + request.getLocalPort() + path, reuse);
    if (name == null) {
      throw new ResponseStatusException(NOT_FOUND);
    }
    return name;
  }

  @GetMapping("/{name}/{file}")
  public ResponseEntity<Resource> getFile(@PathVariable("name") String name, @PathVariable("file") String fileName) {
    File file = HlsVideoStream.getFile(name, fileName);
    if (file == null) {
      throw new ResponseStatusException(NOT_FOUND);
    }
    return ResponseEntity.ok().contentType(MediaType.parseMediaType(HlsVideoStream.getContentType(file))).body(new FileSystemResource(file));
  }
}
