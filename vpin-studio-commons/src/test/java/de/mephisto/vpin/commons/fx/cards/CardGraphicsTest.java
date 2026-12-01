package de.mephisto.vpin.commons.fx.cards;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.cfg.EnumFeature;
import tools.jackson.databind.json.JsonMapper;

import de.mephisto.vpin.restclient.cards.CardData;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.cards.CardResolution;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.scene.Scene;
import javafx.scene.layout.BorderPane;
import javafx.stage.Stage;


public class CardGraphicsTest extends Application {


  @Test
  public void generateHighscoreCard() throws Exception {
    CountDownLatch countDownLatch = new CountDownLatch(1);
    // a failure on the FX thread does not reach JUnit, so it is passed back to the test thread
    AtomicReference<Throwable> error = new AtomicReference<>();
    Runnable test = () -> {
      try {
        CardResolution res = CardResolution.HDReady;
        CardGraphicsHighscore graphics = generateHighscore(true);
        graphics.resize(res.toWidth(), res.toHeight());
        BufferedImage image = graphics.snapshot();
        assertNotNull(image);
        //ImageUtil.write(image, new File("c:/temp/highscord_raw.png"));

        graphics = generateHighscore(false);
        graphics.resize(res.toWidth(), res.toHeight());
        image = graphics.snapshot();
        assertNotNull(image);
        //ImageUtil.write(image, new File("c:/temp/highscord.png"));
      }
      catch (Throwable e) {
        error.set(e);
      }
      finally {
        countDownLatch.countDown();
      }
    };
    try {
      Platform.startup(test);
    }
    catch (IllegalStateException e) {
      // toolkit already started by another test in this JVM
      Platform.runLater(test);
    }
    assertTrue(countDownLatch.await(60, TimeUnit.SECONDS), "card generation timed out");
    if (error.get() != null) {
      fail(error.get());
    }
  }

  public CardTemplate loadTemplate(String filename) throws IOException {
    try (InputStream in = getClass().getResourceAsStream(filename)) {
      JsonMapper objectMapper = JsonMapper.builder()
          .disable(EnumFeature.WRITE_ENUMS_USING_TO_STRING)
          .disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
          .disable(EnumFeature.READ_ENUMS_USING_TO_STRING)
          .build();
      return objectMapper.readValue(in, CardTemplate.class);	
    }
  }


  public CardGraphicsHighscore generateHighscore(boolean useRawScore) throws IOException {
    CardGraphicsHighscore graphics = new CardGraphicsHighscore(true);
    CardTemplate template = loadTemplate("template.json");
    template.setRawScore(useRawScore);
    graphics.setTemplate(template);

    CardData data = CardDataMock.create();
    graphics.setData(data, CardResolution.HD.toWidth(), CardResolution.HD.toHeight());

    return graphics;
  }

  @Override
  public void start(final Stage stage) throws IOException {
  
    BorderPane layout = new BorderPane();
    stage.setScene(new Scene(layout, 800, 450));

    CardGraphicsHighscore graphics = generateHighscore(true);
    graphics.setMaintainAspectRatio(false);
    layout.setCenter(graphics);
    
    stage.show();
  }

  public static void main(String[] args) {
    Application.launch(args);
  }
}
