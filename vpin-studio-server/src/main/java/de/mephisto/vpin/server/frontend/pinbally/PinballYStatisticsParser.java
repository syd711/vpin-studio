package de.mephisto.vpin.server.frontend.pinbally;

import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.frontend.PlaylistGame;
import de.mephisto.vpin.server.frontend.FrontendConnector;
import de.mephisto.vpin.server.games.Game;
import de.mephisto.vpin.server.games.GameEmulator;
import de.mephisto.vpin.server.playlists.Playlist;
import org.apache.commons.csv.*;
import org.apache.commons.lang3.BooleanUtils;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.Strings;
import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public class PinballYStatisticsParser {
  private final static Logger LOG = LoggerFactory.getLogger(PinballYStatisticsParser.class);

  private final DateTimeFormatter statisticsFormatter = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

  private FrontendConnector connector;

  private String[] headers = StringUtils.split("Game,Last Played,Play Count,Play Time,Is Favorite,Rating,Audio Volume,Categories,Is Hidden,Date Added,High Score Style,Marked For Capture,Show When Running", ",");

  public PinballYStatisticsParser(FrontendConnector connector) {
    this.connector = connector;
  }

  @NonNull
  private File getGameStatsFile() {
    File installationFolder = connector.getInstallationFolder();
    return new File(installationFolder, "/GameStats.csv");
  }

  public void getAlxData(Collection<GameEmulator> emus, List<TableAlxEntry> stats, Set<Integer> favs, List<Playlist> playlists) {
    getGameData(emus, (record, g) -> getAlxData(record, stats, favs, playlists, g));
  }

  private void getAlxData(CSVRecord record, List<TableAlxEntry> stats, Set<Integer> favs, List<Playlist> playlists, Game game) {
    if (game == null) {
      return;
    }

    // collect favorites
    String fav = safeGet(record, "Is Favorite");
    boolean isFav = fav != null && BooleanUtils.toBoolean(fav);
    if (favs != null && isFav) {
      favs.add(game.getId());
    }

    // collect table stats
    String lastPlayed = safeGet(record, "Last Played");
    if (stats != null && lastPlayed != null) {
      TableAlxEntry e = new TableAlxEntry();
      
      e.setDisplayName(game.getGameDisplayName());
      e.setGameId(game.getId());
      e.setUniqueId(game.getId());

      try {
        Instant lastPlayedInstant = LocalDateTime.parse(lastPlayed, statisticsFormatter)
            .atZone(ZoneId.systemDefault()).toInstant();
        e.setLastPlayed(OffsetDateTime.ofInstant(lastPlayedInstant, ZoneId.systemDefault()));
      }
      catch (Exception ex) {
        LOG.error("Cannot parse date {}, {}", lastPlayed, ex.getMessage());
      }

      String playTime = safeGet(record, "Play Time");
      if (StringUtils.isNotEmpty(playTime)) {
        e.setTimePlayedSecs(Integer.parseInt(playTime));
      }
      String playCount = safeGet(record, "Play Count");
      if (StringUtils.isNotEmpty(playCount)) {
        e.setNumberOfPlays(Integer.parseInt(playCount));
      }
      stats.add(e);
    }

    // collect playlists
    String categories = safeGet(record, "Categories");
    if (playlists != null && categories != null) {
      String[] cats = StringUtils.split(categories, ",");
      for (String cat: cats) {
        Playlist p = getPlaylist(playlists, cat);
        if (p == null) {
          p = new Playlist();
          p.setId(playlists.size());
          p.setEmulatorId(game.getEmulatorId());
          p.setName(cat);
          // don't set mediaName, studio will use the name
          playlists.add(p);
        }

        PlaylistGame pg = new PlaylistGame();
        pg.setId(game.getId());
        pg.setPlayed(lastPlayed != null);
        pg.setFav(isFav);
        pg.setGlobalFav(false);
    
        p.addGame(pg);
      }
    }
  }

  private String safeGet(CSVRecord record, String name) {
    return record.isSet(name) ? record.get(name) : null;
  }

  private Playlist getPlaylist(List<Playlist> playlists, String cat) {
    return playlists.stream().filter(pl -> Strings.CI.equals(pl.getName(), cat)).findFirst().orElse(null);
  }

  //------------------------------------

  private void getGameData(Collection<GameEmulator> emus, RecordVisitor visitor) {
    if (getGameStatsFile().exists()) {
      if (!getGameData(emus, visitor, "UTF-8")) {
        getGameData(emus, visitor, "UTF-16");
      }
    }
  }
  private boolean getGameData(Collection<GameEmulator> emus, RecordVisitor visitor, String charset) {
    try (FileReader fileReader = new FileReader(getGameStatsFile(), Charset.forName(charset))) {

      CSVFormat format = CSVFormat.RFC4180.builder()
        .setHeader(new String[0])
        .setIgnoreEmptyLines(true)
        .setQuoteMode(QuoteMode.NON_NUMERIC)
        .setQuote('"')
        .setTrim(true)
        .get();

      CSVParser parser = format.parse(fileReader);

      // check parsing and presence of columns
      if (!parser.getHeaderMap().containsKey("Game")) {
        return false;
      }

      Iterator<CSVRecord> iterator = parser.iterator();
      while (iterator.hasNext()) {
        CSVRecord record = iterator.next();
        String game = safeGet(record, "Game");
        for (GameEmulator emu : emus) {
          if (Strings.CI.endsWith(game, "." + emu.getName())) {
            String gameName = StringUtils.substringBefore(game, "." + emu.getName());
            Game g = connector.getGameByName(emu.getId(), gameName);
            try {
              visitor.accept(record, g);
            }
            catch (Exception ge) {
              LOG.error("Ignored error while processing record for game {}, {}", game, ge.getMessage());
            } 
            break;
          }
        }
      }
      return true;
    }
    catch (Exception e) {
      LOG.error("cannot read GameStats.csv", e);
      return false;
    }
  }

  //------------------------------------

  public void writeFavorite(Game game, boolean favorite) {
    writeGameData(game, (values, g) -> {
      if (favorite) {
        values.put("Is Favorite", "Yes");
      } else {
        values.put("Is Favorite", "");
      }
    });
  };

  public boolean writeNumberOfPlayed(Game game, long nbPlayed) {
    return writeGameData(game, (values, g) -> {
      values.put("Play Count", Long.toString(nbPlayed));
    });
  };

  public boolean writeSecondsPlayed(Game game, long secsPlayed) {
    return writeGameData(game, (values, g) -> {
      values.put("Play Time", Long.toString(secsPlayed));
    });
  };

  public void writePlaylistGame(Game game, Playlist pl) {
    writeGameData(game, (record, g) -> {
      String categories = record.get("Categories");
      List<String> cats= categories == null ? new ArrayList<>() :
        Stream.of(categories.split(",")).map(String::trim).collect(Collectors.toList());
      
      // if the game is in the Playlist, make sure the playlist is in the categories of the game
      if (pl.containsGame(g.getId())) {
        if (!cats.contains(pl.getName())) {
          cats.add(pl.getName());
        }
      }
      else {
        if (cats.contains(pl.getName())) {
          cats.remove(pl.getName());
        }
      }

      record.put("Categories", String.join(",", cats));
    });
  }

  public boolean writeStat(Game game, TableAlxEntry stat) {
    return writeGameData(game, (values, g) -> {
      values.put("Play Time", Long.toString(stat.getTimePlayedSecs()));
      values.put("Play Count", Long.toString(stat.getNumberOfPlays()));
      if (stat.getLastPlayed() != null) {
        values.put("Last Played", stat.getLastPlayed().atZoneSameInstant(ZoneId.systemDefault()).format(statisticsFormatter));
      }
    });
  }

  private boolean writeGameData(Game g, RecordBuilder builder) {

    File gamestats = getGameStatsFile();
    File gamestatsW = new File(gamestats.getParentFile(), gamestats.getName() + ".temp");
  
    CSVFormat format = CSVFormat.RFC4180.builder()
      .setHeader(headers)
      .setIgnoreEmptyLines(true)
      .setQuoteMode(QuoteMode.MINIMAL)
      .setQuote('"')
      .setTrim(true)
      .get();

    GameEmulator emu = connector.getEmulator(g.getEmulatorId());
    String gameKey = g.getGameName() + "." + emu.getName();

    // all rows are copied, also the ones of other emulators and of tables unknown to Studio
    List<Map<String, String>> rows = readAllRows();
    if (rows == null) {
      LOG.error("Cannot read {}, statistics not saved", gamestats);
      return false;
    }

    try (CSVPrinter printer = new CSVPrinter(new FileWriter(gamestatsW, Charset.forName("UTF-16")), format)) {
      boolean found = false;
      for (Map<String, String> values : rows) {
        if (Strings.CI.equals(values.get("Game"), gameKey)) {
          builder.collectValues(values, g);
          found = true;
        }
        printRecord(printer, values);
      }
      if (!found) {
        Map<String, String> values = new HashMap<>();
        values.put("Game", gameKey);
        builder.collectValues(values, g);
        printRecord(printer, values);
      }
    }
    catch (Exception ioe) {
      // the temp file is incomplete, it must not replace the statistics
      LOG.error("Cannot write data, statistics not saved", ioe);
      if (!gamestatsW.delete()) {
        LOG.warn("Cannot delete temp file {}", gamestatsW);
      }
      return false;
    }

    // now this is done, switch files
    try {
      if (gamestats.exists()) {
        Files.delete(gamestats.toPath());
      }
      return gamestatsW.renameTo(gamestats);
    }
    catch (IOException ioe) {
      LOG.error("Cannot delete file {}, statistics not saved !", gamestats, ioe);
      return false;
    }
  }

  /**
   * Reads all rows of the GameStats.csv, the file is written as UTF-16 but may be UTF-8.
   *
   * @return the rows, empty when there is no file yet, null when it cannot be read
   */
  private List<Map<String, String>> readAllRows() {
    File gamestats = getGameStatsFile();
    if (!gamestats.exists()) {
      return new ArrayList<>();
    }
    List<Map<String, String>> rows = readAllRows(gamestats, "UTF-8");
    return rows != null ? rows : readAllRows(gamestats, "UTF-16");
  }

  private List<Map<String, String>> readAllRows(File gamestats, String charset) {
    CSVFormat format = CSVFormat.RFC4180.builder()
        .setHeader(new String[0])
        .setIgnoreEmptyLines(true)
        .setQuoteMode(QuoteMode.NON_NUMERIC)
        .setQuote('"')
        .setTrim(true)
        .get();
    try (FileReader fileReader = new FileReader(gamestats, Charset.forName(charset)); CSVParser parser = format.parse(fileReader)) {
      if (!parser.getHeaderMap().containsKey("Game")) {
        return null;
      }
      List<Map<String, String>> rows = new ArrayList<>();
      for (CSVRecord record : parser) {
        rows.add(record.toMap());
      }
      return rows;
    }
    catch (Exception e) {
      LOG.info("Cannot read {} as {}: {}", gamestats, charset, e.getMessage());
      return null;
    }
  }

  private void printRecord(CSVPrinter printer, Map<String, String> values) throws IOException {
    for (String header : headers) {
      printer.print(values.get(header));
    }
    printer.println();
  }
  
  //------------------------------------


  @FunctionalInterface
  private static interface RecordVisitor {
    void accept(CSVRecord record, Game game) throws Exception;
  }

  @FunctionalInterface
  private static interface RecordBuilder {
    void collectValues(Map<String, String> values, Game game) throws Exception;
  }
}
