package de.mephisto.vpin.server.highscores.parsing.nvram;

import static de.mephisto.vpin.server.VPinStudioServer.Features;

import java.util.List;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.annotation.Configuration;

import de.mephisto.vpin.restclient.system.ScoringDB;
import de.mephisto.vpin.server.highscores.parsing.ScoreListFactory;

/**
 * A bridge to NVRam map sub projects
 * The class is registering the various services leveraging pinemhi, Superhac, Tom's logic maps and PinRead
 * - as NvRamOutputToRaw, to convert nvram to raw
 * - as ScoreListAdapter, to parse raw to Scores
 */
@Configuration
public class NvRamParsingConfiguration implements InitializingBean {

  @Override
  public void afterPropertiesSet() throws Exception {
    ScoringDB scoringDB = ScoringDB.load();

    // Order defines how they should be chosen
    if (Features.NVRAM_PARSING_USE_PINEMHI) {
      NvRamParsingWithParser svc = NvRamParsingWithParser.createPinemhiParser(scoringDB);

      // register this service as a converter to convert nvFile to Raw
      RamOutputToScoreTextConverter.registerParser(svc);
      // register this service as an adapter to parse Raw
      ScoreListFactory.registerScoreListAdapter(svc);
    }

    if (Features.NVRAM_PARSING_USE_JAVAMAPS) {
      NvRamParsingWithParser svc = NvRamParsingWithParser.createNvramMapParser(scoringDB);

      // register this service as a converter to convert nvFile to Raw
      RamOutputToScoreTextConverter.registerParser(svc);
      // register this service as an adapter to parse Raw
      ScoreListFactory.registerScoreListAdapter(svc);
    }

    if (Features.NVRAM_PARSING_USE_SUPERHAC) {
      NvRamParsingWithParser svc = NvRamParsingWithParser.createSuperhacParser(scoringDB);

      // register this service as a converter to convert nvFile to Raw
      RamOutputToScoreTextConverter.registerParser(svc);
      // register this service as an adapter to parse Raw
      ScoreListFactory.registerScoreListAdapter(svc);
    }

    // last, so that they are only used for ROMs no other parser supports and existing raw scores keep their format
    for (NvRamParsingWithParser svc : List.of(NvRamParsingWithParser.createPinReadMapParser(), NvRamParsingWithParser.createSpikeParser())) {
      RamOutputToScoreTextConverter.registerParser(svc);
      ScoreListFactory.registerScoreListAdapter(svc);
    }
  }
}
