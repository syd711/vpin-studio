package de.mephisto.vpin.commons.fx.cards;

import de.mephisto.vpin.restclient.cards.CardData;
import de.mephisto.vpin.restclient.cards.CardTemplate;
import de.mephisto.vpin.restclient.highscores.ScoreRepresentation;
import de.mephisto.vpin.restclient.util.ScoreFormatUtil;
import javafx.geometry.VPos;
import javafx.scene.canvas.Canvas;
import javafx.scene.canvas.GraphicsContext;
import javafx.scene.paint.Paint;
import javafx.scene.text.Font;
import javafx.scene.text.Text;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;

import javax.annotation.Nonnull;
import javax.annotation.Nullable;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.ArrayList;
import java.util.List;

/**
 * As we manipulate both dimension in template coordinate system and image coordinate,
 * a WIDTH uppercase refer to template coordinate and width lowercase, refer to the image
 * then width = WIDTH * zoomX and height = HEIGHT * zoomY
 */
public class CardLayerScores extends Canvas implements CardLayer {

  @Override
  public void draw(@Nonnull CardTemplate template, @Nullable CardData data, double zoomX, double zoomY) {
    double width = getWidth();
    double height = getHeight();
    GraphicsContext g = getGraphicsContext2D();
    g.clearRect(0, 0, width, height);

    // Build score blocks

    List<TextBlock> textBlocks = new ArrayList<>();
    TextBlock textBlock = new TextBlock(template);
    if (data != null) {
      if (template.isRawScore()) {
        addCardDataScoreFromRaw(textBlock, data.getRawScore());
      }
      else {
        List<ScoreRepresentation> scores = data.getScores();
        if (template.getMaxScores() > 0 && scores.size() > template.getMaxScores()) {
          scores = scores.subList(0, template.getMaxScores());
        }
        addCardDataScoreFromScoreList(textBlock, scores, template.isRenderPositions(), template.isRenderScoreDates(), template.isRenderNames());
      }
    }

    if (textBlock.isEmpty()) {
      return;
    }
    textBlocks.add(textBlock);

    //----------
    // Now render blocks

    // the font is scaled with zoomY, so the available width must be too
    double WIDTH = width / zoomY;
    double HEIGHT = height / zoomY;

    double fontSIZE = Math.max(template.getScoreFontSize(), 20);
    Font FONT;

    //scale down block until every one is matching
    List<TextColumn> textColumns = null;
    do {
      FONT = createFont(template.getScoreFontName(), template.getScoreFontStyle(), fontSIZE);
      textColumns = createTextColumns(template, textBlocks, FONT, HEIGHT);
    }
    while (computeTotalWIDTH(textColumns, FONT) >= WIDTH && fontSIZE-- > 20);

    Font font = createFont(template.getScoreFontName(), template.getScoreFontStyle(), fontSIZE * zoomY);
    g.setFont(font);
    g.setFill(Paint.valueOf(template.getFontColor()));
    g.setTextBaseline(VPos.CENTER);


    // From here, everything is in image coordinates and measured with the rendered font
    double rowMargin = template.getRowMargin() * zoomY;
    double totalWidth = 0;
    double totalHeight = 0;
    for (int i = 0; i < textColumns.size(); i++) {
      TextColumn textColumn = textColumns.get(i);
      // the gap behind the last column is not visible and must not move the text
      boolean last = i == textColumns.size() - 1;
      totalWidth += last ? textColumn.getTextWidth(font) : textColumn.getWIDTH(FONT) * zoomY;
      totalHeight = Math.max(totalHeight, textColumn.getRenderedHeight(font, rowMargin));
    }

    int alignment = template.getScoresAlignment();
    double x = (width - totalWidth) / 2;
    if (CardTemplate.isOn(alignment, CardTemplate.LEFT)) {
      x = 0;
    }
    else if (CardTemplate.isOn(alignment, CardTemplate.RIGHT)) {
      x = width - totalWidth;
    }

    double y = (height - totalHeight) / 2;
    if (CardTemplate.isOn(alignment, CardTemplate.TOP)) {
      y = 0;
    }
    else if (CardTemplate.isOn(alignment, CardTemplate.BOTTOM)) {
      y = height - totalHeight;
    }

    // text that does not fit is cut off at the end, not at the beginning
    x = Math.max(0, x);
    y = Math.max(0, y);

    for (TextColumn textColumn : textColumns) {
      textColumn.renderAt(g, x, y, rowMargin);
      x += textColumn.getWIDTH(FONT) * zoomY;
    }
  }

  //----------------------------------------------------

  private int computeTotalWIDTH(List<TextColumn> columns, Font FONT) {
    int width = 0;
    for (TextColumn column : columns) {
      width = width + column.getWIDTH(FONT);
    }
    return width;
  }

  List<TextColumn> createTextColumns(CardTemplate template, List<TextBlock> blocks, Font FONT, double HEIGHT) {
    List<TextColumn> columns = new ArrayList<>();
    TextColumn column = new TextColumn();
    double remainingHEIGHT = HEIGHT;
    for (TextBlock block : blocks) {
      while (block != null) {
        double blockHEIGHT = block.getHEIGHT(FONT);
        if (blockHEIGHT < remainingHEIGHT) {
          column.addBlock(block);
          remainingHEIGHT = remainingHEIGHT - blockHEIGHT;
          block = null;
        }
        // do not split a block in a non empty column
        else if (!column.isEmpty()) {
          columns.add(column);
          column = new TextColumn();
          remainingHEIGHT = HEIGHT;
          // same block but in a new empty column
        }
        else {
          TextBlock[] splitBlocks = block.splitToHeight(FONT, remainingHEIGHT);
          column.addBlock(splitBlocks[0]);
          columns.add(column);

          column = new TextColumn();
          remainingHEIGHT = HEIGHT;
          block = splitBlocks[1];
        }
      }
    }
    if (!column.isEmpty()) {
      columns.add(column);
    }
    return columns;
  }

  static class TextColumn {
    private final List<TextBlock> blocks = new ArrayList<>();

    TextColumn() {
    }

    public boolean isEmpty() {
      return blocks.isEmpty();
    }

    public void addBlock(TextBlock block) {
      this.blocks.add(block);
    }

    public int getWIDTH(Font FONT) {
      int WIDTH = 0;
      for (TextBlock block : blocks) {
        WIDTH = Math.max(block.getWIDTH(FONT), WIDTH);
      }
      return WIDTH;
    }


    public void renderAt(GraphicsContext g, double x, double y, double rowMargin) {
      double startY = y;
      for (TextBlock block : blocks) {
        startY = block.renderAt(g, x, startY, rowMargin);
      }
    }

    /**
     * The width of the text only, without the gap to the next column
     */
    public int getTextWidth(Font font) {
      int width = 0;
      for (TextBlock block : blocks) {
        width = Math.max(block.getTextWidth(font), width);
      }
      return width;
    }

    /**
     * The height that is used by {@link #renderAt}
     */
    public double getRenderedHeight(Font font, double rowMargin) {
      double height = 0;
      for (TextBlock block : blocks) {
        height += block.lines.size() * (font.getSize() + rowMargin);
      }
      return height;
    }
  }

  class TextBlock {
    private List<String> lines;
    private List<Boolean> externals;
    private final CardTemplate template;

    TextBlock(CardTemplate template) {
      this.lines = new ArrayList<>();
      this.externals = new ArrayList<>();
      this.template = template;
    }

    public void addLine(String line, boolean isExternal) {
      // trailing whitespaces are not visible, but would move centered and right aligned scores
      this.lines.add(line.stripTrailing());
      this.externals.add(isExternal);
    }

    public double renderAt(GraphicsContext g, double x, double y, double rowMargin) {
      for (int i = 0; i < lines.size(); i++) {
        String line = lines.get(i);
        boolean external = externals.get(i);

        //we add a whitespace for every line, nicer formatting for multi-column
        if (external) {
          g.setFill(Paint.valueOf(template.getFriendsFontColor()));
        }
        else {
          g.setFill(Paint.valueOf(template.getFontColor()));
        }

        double fontSize = g.getFont().getSize();
        g.fillText(line, x, y + (fontSize + rowMargin) / 2);
        y = y + fontSize + rowMargin;
      }
      return y;
    }

    public TextBlock[] splitToHeight(Font FONT, double remainingHEIGHT) {
      int nblines = (int) Math.max(1, remainingHEIGHT / (FONT.getSize() + template.getRowMargin()));
      if (nblines >= lines.size()) {
        // fit so do nothing and return null
        return new TextBlock[]{this, null};
      }
      // else
      TextBlock block1 = new TextBlock(template);
      block1.lines = lines.subList(0, nblines);
      block1.externals = externals.subList(0, nblines);

      TextBlock block2 = new TextBlock(template);
      block2.lines = lines.subList(nblines, lines.size());
      block2.externals = externals.subList(nblines, lines.size());

      return new TextBlock[]{block1, block2};
    }

    public int getHEIGHT(Font font) {
      if (this.lines.isEmpty()) {
        return 0;
      }
      Text theText = new Text(this.lines.getFirst());
      theText.setFont(font);
      return (int) (theText.getBoundsInLocal().getHeight() * this.lines.size()) + (this.lines.size() * template.getRowMargin());
    }

    /**
     * The width of the text including the gap to the next column
     */
    public int getWIDTH(Font font) {
      return getTextWidth(font) + getOffsetForFont(font);
    }

    public int getTextWidth(Font font) {
      int maxWidth = 0;
      for (String line : lines) {
        maxWidth = Math.max(maxWidth, getTextWidth(line, font));
      }
      return maxWidth;
    }

    /**
     * We try to fix the width calculation manually here, depending on the font size
     *
     * @param font
     * @return
     */
    private int getOffsetForFont(Font font) {
      //TODO more guessed :-/
      double size = font.getSize();
      double offset = 10;
      if (size < 30) {
        offset = size * 2.50;
      }
      else if (size < 40) {
        offset = size * 1.5;
      }
      else if (size < 50) {
        offset = size * 1.0;
      }
      else if (size < 60) {
        offset = size * 0.9;
      }
      else if (size < 80) {
        offset = size * 0.5;
      }
      else if (size < 90) {
        offset = size * 0.25;
      }
      else if (size < 100) {
        offset = size * 0.25;
      }
      else if (size < 110) {
        offset = size * 0.10;
      }
      else if (size < 120) {
        offset = size * 0.09;
      }
      else if (size < 130) {
        offset = size * 0.15;
      }
      else if (size < 170) {
        offset = size * 0.01;
      }
      return (int) offset;
    }

    protected int getTextWidth(String text, Font font) {
      Text theText = new Text(text);
      theText.setFont(font);
      return (int) theText.getBoundsInLocal().getWidth();
    }

    public boolean isEmpty() {
      return lines.isEmpty();
    }
  }

/*

    if (summary != null) {
      cardData.setRawScore(summary.getRaw());
      List<String> scores = template.isRawScore() ? 
          getCardDataScoreFromRaw(summary): 
          getCardDataScoreFromScoreList(summary, template.isRenderPositions(), template.isRenderScoreDates());
      cardData.setScores(scores);
    }

*/

  private void addCardDataScoreFromRaw(@NonNull TextBlock text, @Nullable String raw) {
    if (raw != null) {
      String formattedRaw = ScoreFormatUtil.formatRaw(raw);
      for (String line : formattedRaw.split("\n")) {
        text.addLine(line, false);
      }
    }
  }

  private String getPlayerDisplayName(ScoreRepresentation score, boolean renderNames) {
    if (renderNames && score.hasPlayer() && StringUtils.isNotEmpty(score.getPlayer().getName())) {
      return score.getPlayer().getName();
    }
    return score.getPlayerInitials();
  }

  public void addCardDataScoreFromScoreList(TextBlock text, List<ScoreRepresentation> scores, boolean renderPositions, boolean renderDate, boolean renderNames) {
    //calc max length of scores
    int scoreLength = 0;
    int nameLength = 0;
    int maxPosition = 0;
    if (scores != null) {
      for (ScoreRepresentation score : scores) {
        scoreLength = Math.max(scoreLength, score.getFormattedScore().length());
        nameLength = Math.max(nameLength, getPlayerDisplayName(score, renderNames).length());
        maxPosition = Math.max(maxPosition, score.getPosition());
      }
      DateTimeFormatter df = DateTimeFormatter.ofLocalizedDate(FormatStyle.SHORT);

      for (ScoreRepresentation score : scores) {
        String renderString = "";
        if (renderPositions) {
          renderString += StringUtils.leftPad(Integer.toString(score.getPosition()), maxPosition > 9 ? 2 : 1);
          renderString += ". ";
        }

        renderString += StringUtils.rightPad(getPlayerDisplayName(score, renderNames), nameLength);
        renderString += "   ";

        String scoreText = StringUtils.leftPad(score.getFormattedScore(), scoreLength);
        renderString += scoreText;

        if (renderDate && score.hasPlayer() && score.getCreatedAt() != null) {
          renderString += "  ";
          renderString += df.format(score.getCreatedAt().atZone(ZoneId.systemDefault()));
        }

        text.addLine(renderString, score.isExternal());
      }
    }
  }
}
