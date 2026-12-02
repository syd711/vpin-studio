package de.mephisto.vpin.ui.tables.alx;

import de.mephisto.vpin.commons.utils.i18n.Messages;
import de.mephisto.vpin.restclient.alx.AlxBarEntry;
import de.mephisto.vpin.restclient.alx.AlxTileEntry;
import de.mephisto.vpin.restclient.alx.TableAlxEntry;
import de.mephisto.vpin.restclient.frontend.Frontend;
import de.mephisto.vpin.ui.Studio;
import de.mephisto.vpin.ui.util.FrontendUtil;
import de.mephisto.vpin.ui.util.ThemeColors;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.layout.Pane;
import javafx.stage.Stage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.function.Function;
import java.util.function.ToIntFunction;

public class AlxFactory {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final static int COLUMN_COUNT = 5;

  /**
   * Maximum number of rows shown per statistics column, every row is an FXML component.
   */
  public final static int MAX_ROWS = 20;

  /** bar colors, cycled per row as in the original statistics view */
  private static final List<String> BAR_COLORS = List.of(ThemeColors.CHART_BLUE, ThemeColors.CHART_RED, ThemeColors.CHART_ORANGE,
      ThemeColors.CHART_GREEN, ThemeColors.CHART_MAGENTA, ThemeColors.CHART_GRAY, ThemeColors.CHART_BLUE);

  private static String barColor(int row) {
    return BAR_COLORS.get(row % BAR_COLORS.size());
  }

  public static double calculateColumnWidth(Stage stage) {
    if (stage.getTitle().startsWith("VPin Studio")) {
      double width = stage.getWidth();
      width = width - 130; //minus navigation
      return width / COLUMN_COUNT - (12 * 2);
    }
    double width = stage.getWidth();
    return width / 2 - (12 * 2);
  }

  //------------------------------------------- Formatting ----------------------------------------------------------

  /**
   * Full hours, e.g. "5 hrs".
   */
  public static String formatHours(long seconds) {
    return Messages.get("tables.alx.duration.hours", seconds / 3600);
  }

  /**
   * Minutes below one hour, rounded hours with one decimal place above, e.g. "45 min" or "1.9 hrs".
   */
  public static String formatShortDuration(long seconds) {
    if (seconds < 3600) {
      return Messages.get("tables.alx.duration.minutes", seconds / 60);
    }
    return Messages.get("tables.alx.duration.hours", Math.round(seconds / 360d) / 10d);
  }

  /**
   * Hours and minutes, e.g. "5 hrs, 12 min".
   */
  public static String formatHoursMinutes(long seconds) {
    return Messages.get("tables.alx.duration.hours_minutes", seconds / 3600, (seconds % 3600) / 60);
  }

  //------------------------------------------- Tiles ---------------------------------------------------------------

  public static void createTotalTimeTile(Stage stage, Pane root, List<TableAlxEntry> entries) {
    long total = sum(entries, TableAlxEntry::getTimePlayedSecs);
    addTile(root, new AlxTileEntry(Messages.get("pausemenu.tile_factory.total_time_played"),
        Messages.get("tables.alx.alx_factory.total_emulation_time_of_all_tables"), formatHours(total)));
  }

  public static void createTotalScoresTile(Stage stage, Pane root, List<TableAlxEntry> entries) {
    long total = sum(entries, TableAlxEntry::getScores);
    addTile(root, new AlxTileEntry(Messages.get("pausemenu.tile_factory.total_scores_created"),
        Messages.get("pausemenu.tile_factory.total_amount_of_recorded_scores"), String.valueOf(total)));
  }

  public static void createTotalHighScoresTile(Stage stage, Pane root, List<TableAlxEntry> entries) {
    long total = sum(entries, TableAlxEntry::getHighscores);
    addTile(root, new AlxTileEntry(Messages.get("tables.alx.alx_factory.total_highscores_created"),
        Messages.get("tables.alx.alx_factory.total_amount_of_times_a_1_score_has_been_created"), String.valueOf(total)));
  }

  public static void createAvgWeekTimeTile(Stage stage, Pane root, List<TableAlxEntry> entries, OffsetDateTime start) {
    long total = sum(entries, TableAlxEntry::getTimePlayedSecs);

    long weeks = ChronoUnit.WEEKS.between(start, OffsetDateTime.now());
    if (weeks <= 0) {
      weeks = 1;
    }

    String dateString = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(start);
    addTile(root, new AlxTileEntry(Messages.get("tables.alx.alx_factory.avg_playtime_week"),
        Messages.get("tables.alx.alx_factory.average_time_played_every_week_starting", dateString), formatShortDuration(total / weeks)));
  }

  public static void createTotalGamesPlayedTile(Stage stage, Pane root, List<TableAlxEntry> entries) {
    long total = sum(entries, TableAlxEntry::getNumberOfPlays);
    Frontend frontend = Studio.client.getFrontendService().getFrontendCached();
    addTile(root, new AlxTileEntry(Messages.get("pausemenu.tile_factory.total_games_played"),
        FrontendUtil.replaceName(Messages.get("tables.alx.alx_factory.total_number_of_table_launches_from_frontend"), frontend),
        String.valueOf(total)));
  }

  //------------------------------------------- Columns -------------------------------------------------------------

  public static void createRecordedScores(Stage stage, Pane root, List<TableAlxEntry> entries) {
    createBarColumn(root, entries, TableAlxEntry::getScores, e -> String.valueOf(e.getScores()));
  }

  public static void createLongestPlayed(Stage stage, Pane root, List<TableAlxEntry> entries) {
    createBarColumn(root, entries, TableAlxEntry::getTimePlayedSecs, e -> formatHoursMinutes(e.getTimePlayedSecs()));
  }

  public static void createMostPlayed(Stage stage, Pane root, List<TableAlxEntry> entries) {
    createBarColumn(root, entries, TableAlxEntry::getNumberOfPlays, e -> String.valueOf(e.getNumberOfPlays()));
  }

  public static void createLastPlayed(Stage stage, Pane root, List<TableAlxEntry> entries) {
    root.getChildren().clear();

    // tables that have never been played have no date
    List<TableAlxEntry> statEntries = entries.stream()
        .filter(e -> e.getLastPlayed() != null)
        .sorted(Comparator.comparing(TableAlxEntry::getLastPlayed).reversed())
        .limit(MAX_ROWS)
        .toList();

    DateTimeFormatter formatter = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM);
    for (TableAlxEntry alxEntry : statEntries) {
      addBar(root, new AlxBarEntry(alxEntry.getDisplayName(), formatter.format(alxEntry.getLastPlayed()), -1,
          barColor(root.getChildren().size()), alxEntry.getGameId()));
    }
  }

  /**
   * Adds a bar for the top {@link #MAX_ROWS} entries with a positive value, sorted descending.
   */
  private static void createBarColumn(Pane root, List<TableAlxEntry> entries, ToIntFunction<TableAlxEntry> value,
                                      Function<TableAlxEntry, String> text) {
    root.getChildren().clear();

    List<TableAlxEntry> statEntries = entries.stream()
        .filter(e -> value.applyAsInt(e) > 0)
        .sorted(Comparator.comparingInt(value).reversed())
        .limit(MAX_ROWS)
        .toList();
    if (statEntries.isEmpty()) {
      return;
    }

    long maxValue = value.applyAsInt(statEntries.getFirst());
    for (TableAlxEntry alxEntry : statEntries) {
      int percentage = (int) (value.applyAsInt(alxEntry) * 100L / maxValue);
      addBar(root, new AlxBarEntry(alxEntry.getDisplayName(), text.apply(alxEntry), percentage,
          barColor(root.getChildren().size()), alxEntry.getGameId()));
    }
  }

  //------------------------------------------- Helper --------------------------------------------------------------

  private static long sum(List<TableAlxEntry> entries, ToIntFunction<TableAlxEntry> value) {
    long total = 0;
    for (TableAlxEntry entry : entries) {
      total += value.applyAsInt(entry);
    }
    return total;
  }

  private static void addTile(Pane root, AlxTileEntry tileEntry) {
    try {
      FXMLLoader loader = new FXMLLoader(AlxTileEntryController.class.getResource("alx-tile-entry.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      AlxTileEntryController controller = loader.getController();
      controller.refresh(tileEntry);
      root.getChildren().add(builtInRoot);
    }
    catch (IOException e) {
      LOG.error("Failed to load tile: " + e.getMessage(), e);
    }
  }

  private static void addBar(Pane root, AlxBarEntry entry) {
    try {
      FXMLLoader loader = new FXMLLoader(AlxBarEntryController.class.getResource("alx-bar-entry.fxml"));
      loader.setResources(Messages.getBundle());
      Parent builtInRoot = loader.load();
      AlxBarEntryController controller = loader.getController();
      controller.refresh(entry);
      root.getChildren().add(builtInRoot);
    }
    catch (IOException e) {
      LOG.error("Failed to load bar: " + e.getMessage(), e);
    }
  }
}
