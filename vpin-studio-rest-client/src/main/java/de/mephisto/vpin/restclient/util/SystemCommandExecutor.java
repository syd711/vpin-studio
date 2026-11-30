package de.mephisto.vpin.restclient.util;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * This class can be used to execute a system command from a Java application.
 * See the documentation for the public methods of this class for more
 * information.
 * <p/>
 * Documentation for this class is available at this URL:
 * <p/>
 * http://devdaily.com/java/java-processbuilder-process-system-exec
 * <p/>
 * <p/>
 * Copyright 2010 alvin j. alexander, devdaily.com.
 * <p/>
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU Lesser Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 * <p/>
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Lesser Public License for more details.
 * <p/>
 * You should have received a copy of the GNU Lesser Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 * <p/>
 * Please ee the following page for the LGPL license:
 * http://www.gnu.org/licenses/lgpl.txt
 */
public class SystemCommandExecutor {
  private final static Logger LOG = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

  private final List<String> commandInformation;
  private final String adminPassword;
  private ThreadedStreamHandler inputStreamHandler;
  private ThreadedStreamHandler errorStreamHandler;
  private volatile Process process;
  private boolean enableLogging = false;
  private boolean logCommand = true;
  private String commandError;
  private File dir;
  private boolean ignoreError;
  private final Map<String,String> env = new HashMap<>();
  private String codePage;
  private final boolean prependCmd;

  /**
   * Pass in the system command you want to run as a List of Strings, as shown here:
   * <p/>
   * List<String> commands = new ArrayList<>();
   * commands.add("/sbin/ping");
   * commands.add("-c");
   * commands.add("5");
   * commands.add("www.google.com");
   * SystemCommandExecutor commandExecutor = new SystemCommandExecutor(commands);
   * commandExecutor.executeCommand();
   * <p/>
   * Note: I've removed the other constructor that was here to support executing
   * the sudo command. I'll add that back in when I get the sudo command
   * working to the point where it won't hang when the given password is
   * wrong.
   *
   * @param commandInformation The command you want to run.
   */
  public SystemCommandExecutor(final List<String> commandInformation) {
    this(commandInformation, true);
  }

  /**
   * @param prependCmd run the command through "cmd.exe /c". Ignored outside Windows, where there is no cmd.exe
   *                   and the command is executed directly.
   */
  public SystemCommandExecutor(final List<String> commandInformation, boolean prependCmd) {
    this.prependCmd = prependCmd && OSUtil.isWindows();
    if (commandInformation == null) {
      throw new NullPointerException("The commandInformation is required.");
    }
    this.commandInformation = new ArrayList<>(commandInformation);
    this.adminPassword = null;
  }

  public void setEnv(@NonNull String key, @NonNull String value) {
    env.put(key, value);
  }

  /**
   * When you run cmd.exe, it has its own encoding/codepage settings
   * that can override or interfere with the environment variables you set.
   * Windows uses code pages rather than the Unix-style locale system.
   * @param codePage e.g. 65001 = UTF-8
   */
  public void setCodePage(@NonNull String codePage) {
    this.codePage = codePage;
  }

  public void setIgnoreError(boolean ignoreError) {
    this.ignoreError = ignoreError;
  }

  public void enableLogging(boolean b) {
    this.enableLogging = b;
  }

  /**
   * @param b false to skip the "System Command: …" info line written for every execution
   */
  public void setLogCommand(boolean b) {
    this.logCommand = b;
  }

  public void executeCommandAsync() {
    Thread t = new Thread() {
      @Override
      public void run() {
        try {
          execute();
        }
        catch (Exception e) {
          LOG.error("Failed to execute command " + Joiner.on(" ").join(commandInformation) + ": " + e.getMessage(), e);
        }
      }
    };
    t.setName("Async. Executor for " + Joiner.on(" ").join(commandInformation));
    t.start();
  }

  public int executeCommand() throws IOException, InterruptedException {
    return execute();
  }

  private int execute() throws IOException, InterruptedException {
    int exitValue = -99;

    try {
      if (prependCmd && !commandInformation.getFirst().equalsIgnoreCase("cmd.exe")) {
        this.commandInformation.addFirst( "/c");
        this.commandInformation.addFirst( "cmd.exe");

        if(this.codePage != null) {
          this.commandInformation.add(2, "chcp");
          this.commandInformation.add(3, codePage);
          this.commandInformation.add(4, "&&");
        }
      }

      if (logCommand) {
        LOG.info("System Command: " + (this.dir != null ? dir.getAbsolutePath() : "") + "> " + String.join(" ", commandInformation));
      }

      ProcessBuilder pb = new ProcessBuilder(commandInformation);
      pb.environment().putAll(env);

      if (dir != null) {
        pb.directory(dir);
      }

      process = pb.start();

      // you need this if you're going to write something to the command's input stream
      // (such as when invoking the 'sudo' command, and it prompts you for a password).
      OutputStream stdOutput = process.getOutputStream();

      // i'm currently doing these on a separate line here in case i need to set them to null
      // to get the threads to stop.
      // see http://java.sun.com/j2se/1.5.0/docs/guide/misc/threadPrimitiveDeprecation.html
      InputStream inputStream = process.getInputStream();
      InputStream errorStream = process.getErrorStream();

      // these need to run as java threads to get the standard output and error from the command.
      // the inputstream handler gets a reference to our stdOutput in case we need to write
      // something to it, such as with the sudo command
      inputStreamHandler = new ThreadedStreamHandler(Joiner.on(" ").join(commandInformation), inputStream, stdOutput, adminPassword);
      inputStreamHandler.enableLog(enableLogging);
      errorStreamHandler = new ThreadedStreamHandler(Joiner.on(" ").join(commandInformation), errorStream);
      errorStreamHandler.enableLog(enableLogging);

      inputStreamHandler.start();
      errorStreamHandler.start();

      exitValue = process.waitFor();

      inputStreamHandler.stopThread();
      errorStreamHandler.stopThread();
      return exitValue;
    }
    catch (Exception e) {
      if (ignoreError) {
        LOG.info("Failed to execute system command '" + Joiner.on(" ").join(commandInformation) + "': exit code " + exitValue + ", " + e.getMessage());
      }
      else {
        LOG.error("Failed to execute system command '" + Joiner.on(" ").join(commandInformation) + "': exit code " + exitValue + ", " + e.getMessage());
        throw e;
      }
    }
    return -1;
  }

  /**
   * Kills the process including all of its child processes. Commands are run through "cmd.exe /c" by default,
   * so destroying the process alone would only end cmd.exe and leave the actual command running.
   */
  public void killProcess() {
    Process p = process;
    if (p == null) {
      return;
    }
    p.descendants().forEach(ProcessHandle::destroyForcibly);
    p.destroyForcibly();
  }

  /**
   * Get the standard output (stdout) from the command you just exec'd.
   */
  public StringBuilder getStandardOutputFromCommand() {
    if (inputStreamHandler != null) {
      return inputStreamHandler.getOutputBuffer();
    }
    return new StringBuilder();
  }

  /**
   * Get the standard error (stderr) from the command you just exec'd.
   */
  public StringBuilder getStandardErrorFromCommand() {
    if (commandError != null) {
      return new StringBuilder(commandError);
    }

    if (errorStreamHandler != null) {
      return errorStreamHandler.getOutputBuffer();
    }

    return new StringBuilder();
  }

  public void setDir(File dir) {
    this.dir = dir;
  }
}
