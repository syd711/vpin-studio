package de.mephisto.vpin.connectors.wovp;

import de.mephisto.vpin.connectors.wovp.models.UploadResponse;
import de.mephisto.vpin.connectors.wovp.models.UploadResponseData;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class WovpSubmitErrorsTest {

  private static UploadResponse response(List<String> errors) {
    UploadResponseData data = new UploadResponseData();
    data.setErrors(errors);
    UploadResponse response = new UploadResponse();
    response.setData(data);
    return response;
  }

  @Test
  public void errorsFailTheSubmission() {
    IOException e = assertThrows(IOException.class, () -> Wovp.checkErrors(response(List.of("Invalid image", "Too large"))));
    assertEquals("Invalid image, Too large", e.getMessage());
  }

  @Test
  public void responsesWithoutErrorsAreAccepted() {
    assertDoesNotThrow(() -> Wovp.checkErrors(response(List.of())));
    assertDoesNotThrow(() -> Wovp.checkErrors(response(null)));
    assertDoesNotThrow(() -> Wovp.checkErrors(new UploadResponse()));
    assertDoesNotThrow(() -> Wovp.checkErrors(null));
  }
}
