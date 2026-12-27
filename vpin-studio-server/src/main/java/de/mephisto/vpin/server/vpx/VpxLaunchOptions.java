package de.mephisto.vpin.server.vpx;

import de.mephisto.vpin.server.games.GameEmulator;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The VPX command line options of an emulator's launch line that move its settings: {@code -PrefPath <folder>} (the
 * preference folder, holding VPinballX.ini) and {@code -Ini <file>} (the settings file itself), see
 * https://github.com/vpinball/vpinball/issues/4661. VPX accepts both with "-" or "/" in any case.
 * <p>
 * The launch line is the frontend's launch script (PinUP Popper, a batch script) and the emulator parameters
 * (PinballX). Batch comments are skipped, {@code %VAR%} is resolved from the {@code SET} lines of the script and the
 * environment, {@code [DIREMU]} is the installation folder. A path that still holds a placeholder is ignored.
 * Relative paths are relative to the installation folder (the launch scripts {@code cd} into it).
 */
public record VpxLaunchOptions(@Nullable File prefPath, @Nullable File iniFile) {
  private final static Logger LOG = LoggerFactory.getLogger(VpxLaunchOptions.class);

  public static final VpxLaunchOptions NONE = new VpxLaunchOptions(null, null);

  private static final Pattern SET = Pattern.compile("^set\\s+\"?([^=\"\\s]+)=(.*?)\"?\\s*$", Pattern.CASE_INSENSITIVE);
  /** a line of a batch script continued with "^" */
  private static final Pattern LINE_CONTINUATION = Pattern.compile("\\^[ \\t]*\\r?\\n");
  private static final Pattern VPX_EXE = Pattern.compile("(?:^|[\\\\/(\\]])(vpinballx[^\\\\/\\[\\]%]*\\.exe)$", Pattern.CASE_INSENSITIVE);
  private static final Pattern VARIABLE = Pattern.compile("%([^%\\s]+)%");

  public boolean isEmpty() {
    return prefPath == null && iniFile == null;
  }

  /**
   * The command line arguments that give a VPX process started by the Studio the same settings.
   */
  @NonNull
  public List<String> toArguments() {
    List<String> args = new ArrayList<>();
    if (prefPath != null) {
      args.add("-PrefPath");
      args.add(prefPath.getAbsolutePath());
    }
    if (iniFile != null) {
      args.add("-Ini");
      args.add(iniFile.getAbsolutePath());
    }
    return args;
  }

  /**
   * The settings options as written in the launch line and the values that could not be resolved.
   *
   * @param options    the raw options, e.g. {@code -PrefPath "%VPX%\Settings"}, empty if there are none
   * @param unresolved the option values that still hold a placeholder and are ignored
   */
  public record LaunchLine(@NonNull VpxLaunchOptions resolved, @NonNull List<String> options, @NonNull List<String> unresolved) {
    public static final LaunchLine NONE = new LaunchLine(VpxLaunchOptions.NONE, List.of(), List.of());
  }

  @NonNull
  public static VpxLaunchOptions of(@Nullable GameEmulator emulator) {
    return inspect(emulator).resolved();
  }

  /**
   * Like {@link #of(GameEmulator)}, with the raw options and the unresolved values.
   */
  @NonNull
  public static LaunchLine inspect(@Nullable GameEmulator emulator) {
    if (emulator == null || !emulator.isVpxEmulator()) {
      return LaunchLine.NONE;
    }
    StringBuilder launchLine = new StringBuilder();
    if (!StringUtils.isEmpty(emulator.getExeParameters())) {
      launchLine.append(emulator.getExeParameters()).append('\n');
    }
    if (emulator.getLaunchScript() != null && !StringUtils.isEmpty(emulator.getLaunchScript().getScript())) {
      launchLine.append(emulator.getLaunchScript().getScript());
    }
    return inspect(launchLine.toString(), emulator.getInstallationFolder(), System.getenv());
  }

  /**
   * The VPX executable of the command that starts the table (the one with {@code -play}), e.g.
   * {@code start "" /D "%VPX%" "%VPX%\\VPinballX_BGFX64.exe" -play "[GAMEFULLNAME]"}. Other commands, like a
   * {@code taskkill} of another build, are ignored.
   *
   * @return the file name of the executable, null if the script starts none or its name can not be resolved
   */
  @Nullable
  public static String findStartedExe(@Nullable String launchScript) {
    return findStartedExe(launchScript, System.getenv());
  }

  @Nullable
  static String findStartedExe(@Nullable String launchScript, @NonNull Map<String, String> environment) {
    if (StringUtils.isBlank(launchScript)) {
      return null;
    }
    Map<String, String> variables = toVariables(environment);
    for (String line : readCommands(launchScript)) {
      if (readVariable(line, variables)) {
        continue;
      }
      String exeName = null;
      for (String token : tokenize(line)) {
        if (exeName != null && isOption(token, "play")) {
          return exeName;
        }
        Matcher exe = VPX_EXE.matcher(resolveVariables(token, variables).strip());
        if (exeName == null && exe.find()) {
          exeName = exe.group(1);
        }
      }
    }
    return null;
  }

  /**
   * @return the lines of the script without empty lines and comments
   */
  @NonNull
  private static List<String> readCommands(@NonNull String script) {
    List<String> commands = new ArrayList<>();
    for (String rawLine : LINE_CONTINUATION.matcher(script).replaceAll(" ").split("\\r?\\n")) {
      String line = rawLine.strip();
      if (line.startsWith("@")) {
        line = line.substring(1).strip();
      }
      String lower = line.toLowerCase(Locale.ROOT);
      if (line.isEmpty() || lower.equals("rem") || lower.startsWith("rem ") || line.startsWith("::")) {
        continue;
      }
      commands.add(line);
    }
    return commands;
  }

  /**
   * Variable names are not case-sensitive in batch scripts.
   */
  @NonNull
  private static Map<String, String> toVariables(@NonNull Map<String, String> environment) {
    Map<String, String> variables = new HashMap<>();
    environment.forEach((k, v) -> variables.put(k.toLowerCase(Locale.ROOT), v));
    return variables;
  }

  /**
   * @return true if the line is a {@code SET} command, its value is added to the variables
   */
  private static boolean readVariable(@NonNull String line, @NonNull Map<String, String> variables) {
    Matcher set = SET.matcher(line);
    if (!set.matches()) {
      return false;
    }
    variables.put(set.group(1).toLowerCase(Locale.ROOT), resolveVariables(set.group(2).strip(), variables));
    return true;
  }

  /**
   * Replaces the known variables, unknown ones are kept.
   */
  @NonNull
  private static String resolveVariables(@NonNull String value, @NonNull Map<String, String> variables) {
    return VARIABLE.matcher(value).replaceAll(m -> {
      String variable = variables.get(m.group(1).toLowerCase(Locale.ROOT));
      return Matcher.quoteReplacement(variable != null ? variable : m.group());
    });
  }

  @NonNull
  static VpxLaunchOptions parse(@Nullable String launchLine, @NonNull File installationFolder, @NonNull Map<String, String> environment) {
    return inspect(launchLine, installationFolder, environment).resolved();
  }

  @NonNull
  static LaunchLine inspect(@Nullable String launchLine, @NonNull File installationFolder, @NonNull Map<String, String> environment) {
    if (StringUtils.isBlank(launchLine)) {
      return LaunchLine.NONE;
    }
    List<String> options = new ArrayList<>();
    List<String> unresolved = new ArrayList<>();
    Map<String, String> variables = toVariables(environment);

    File prefPath = null;
    File iniFile = null;
    for (String line : readCommands(launchLine)) {
      if (readVariable(line, variables)) {
        continue;
      }

      List<String> tokens = tokenize(line);
      for (int i = 0; i < tokens.size() - 1; i++) {
        String option = tokens.get(i);
        boolean isPrefPath = isOption(option, "PrefPath");
        if (isPrefPath || isOption(option, "Ini")) {
          String value = tokens.get(i + 1);
          options.add(option + " " + (value.contains(" ") ? "\"" + value + "\"" : value));
          File file = toFile(value, installationFolder, variables);
          if (file == null) {
            unresolved.add(value);
          }
          else if (isPrefPath && prefPath == null) {
            prefPath = file;
          }
          else if (!isPrefPath && iniFile == null) {
            iniFile = file;
          }
        }
      }
    }
    VpxLaunchOptions resolved = prefPath == null && iniFile == null ? NONE : new VpxLaunchOptions(prefPath, iniFile);
    return new LaunchLine(resolved, List.copyOf(options), List.copyOf(unresolved));
  }

  private static boolean isOption(@NonNull String token, @NonNull String name) {
    return token.length() == name.length() + 1 && (token.charAt(0) == '-' || token.charAt(0) == '/') && token.substring(1).equalsIgnoreCase(name);
  }

  /**
   * Splits at whitespace, double quoted parts are kept together (without the quotes).
   */
  @NonNull
  static List<String> tokenize(@NonNull String line) {
    List<String> tokens = new ArrayList<>();
    StringBuilder current = new StringBuilder();
    boolean quoted = false;
    boolean inToken = false;
    for (char c : line.toCharArray()) {
      if (c == '"') {
        quoted = !quoted;
        inToken = true;
      }
      else if (Character.isWhitespace(c) && !quoted) {
        if (inToken) {
          tokens.add(current.toString());
          current.setLength(0);
          inToken = false;
        }
      }
      else {
        current.append(c);
        inToken = true;
      }
    }
    if (inToken) {
      tokens.add(current.toString());
    }
    return tokens;
  }

  @Nullable
  private static File toFile(@NonNull String value, @NonNull File installationFolder, @NonNull Map<String, String> variables) {
    String path = resolveVariables(value, variables)
        .replaceAll("(?i)\\[DIREMU][\\\\/]?", Matcher.quoteReplacement(installationFolder.getAbsolutePath() + File.separator))
        .strip();
    if (path.isEmpty() || path.contains("[") || path.contains("%")) {
      LOG.info("The VPX launch option value \"{}\" can not be resolved, it is ignored.", value);
      return null;
    }
    File file = new File(path);
    return file.isAbsolute() ? file : new File(installationFolder, path);
  }
}
