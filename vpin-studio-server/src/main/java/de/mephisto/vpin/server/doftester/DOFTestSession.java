package de.mephisto.vpin.server.doftester;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * A PowerShell process wrapping one DOF session: the DirectOutput COM object or libdof, the DOF of the VPX 10.9 plugin.
 * The DOF framework's Finish() call turns off every output on the physical controller (LedWiz/PacLed/etc.),
 * not just the one that was tested, so Init()/Finish() must bracket a whole test session instead of a single toy.
 * <p>
 * Killing the process while a toy is active leaves the output on. It exits on its own when its input is closed.
 */
class DOFTestSession {
  private static final Logger LOG = LoggerFactory.getLogger(DOFTestSession.class);

  private static final long STARTUP_TIMEOUT_MS = 15_000;
  private static final long COMMAND_TIMEOUT_MS = 10_000;
  private static final long SHUTDOWN_TIMEOUT_MS = 5_000;

  // DOF and its drivers may write to the console too
  private static final String RESPONSE_PREFIX = "VPS:";
  private static final String READY = "READY";
  private static final String OK = "OK";
  private static final String EXITED = "the DOF process has exited";

  private static final String SCRIPT = """
      param([string]$DllPath, [string]$RomName)
      function Send([string]$msg) {
        [Console]::Out.WriteLine('VPS:' + $msg)
        [Console]::Out.Flush()
      }

      try {
        Add-Type -Path $DllPath
        $dof = New-Object DirectOutputCom.ComObject
        $dof.Init('B2SServer', '', $RomName)
        Send 'READY'
      }
      catch {
        Send ('ERR:' + $_.Exception.Message)
        exit 1
      }

      try {
        while ($true) {
          $line = [Console]::In.ReadLine()
          if ($null -eq $line) {
            break
          }
          $duration, $elements = $line.Split(' ')
          $result = 'OK'
          try {
            foreach ($element in $elements) {
              $name, $value = $element.Split('=')
              $dof.UpdateNamedTableElement($name, [int]$value)
            }
            Start-Sleep -Milliseconds ([int]$duration)
          }
          catch {
            $result = 'ERR:' + $_.Exception.Message
          }
          finally {
            foreach ($element in $elements) {
              try {
                $dof.UpdateNamedTableElement($element.Split('=')[0], 0)
              }
              catch {
                $result = 'ERR:' + $_.Exception.Message
              }
            }
          }
          Send $result
        }
      }
      finally {
        $dof.Finish()
      }
      """;

  /**
   * libdof only has a C++ API: the exported members of DOF::Config and DOF::DOF are called by their decorated names
   * (64-bit MSVC, "this" is the first argument). The DOF object is allocated here, larger than the class.
   */
  private static final String LIBDOF_SCRIPT = """
      param([string]$DllFolder, [string]$BasePath, [string]$RomName)
      function Send([string]$msg) {
        [Console]::Out.WriteLine('VPS:' + $msg)
        [Console]::Out.Flush()
      }

      $source = @'
      using System;
      using System.Runtime.InteropServices;
      public static class VpsLibDof {
        [DllImport("kernel32.dll", CharSet = CharSet.Unicode, SetLastError = true)]
        public static extern bool SetDllDirectory(string path);
        [DllImport("kernel32.dll", EntryPoint = "RtlZeroMemory")]
        public static extern void ZeroMemory(IntPtr dest, IntPtr size);
        [DllImport("dof64.dll", EntryPoint = "?GetInstance@Config@DOF@@SAPEAV12@XZ", ExactSpelling = true)]
        public static extern IntPtr ConfigGetInstance();
        [DllImport("dof64.dll", EntryPoint = "?SetBasePath@Config@DOF@@QEAAXPEBD@Z", CharSet = CharSet.Ansi, ExactSpelling = true)]
        public static extern void ConfigSetBasePath(IntPtr config, string basePath);
        [DllImport("dof64.dll", EntryPoint = "??0DOF@0@QEAA@XZ", ExactSpelling = true)]
        public static extern IntPtr Create(IntPtr dof);
        [DllImport("dof64.dll", EntryPoint = "?Init@DOF@1@QEAAXPEBD0@Z", CharSet = CharSet.Ansi, ExactSpelling = true)]
        public static extern void Init(IntPtr dof, string tableFilename, string romName);
        [DllImport("dof64.dll", EntryPoint = "?DataReceive@DOF@1@QEAAXDHH@Z", ExactSpelling = true)]
        public static extern void DataReceive(IntPtr dof, sbyte type, int number, int value);
        [DllImport("dof64.dll", EntryPoint = "?Finish@DOF@1@QEAAXXZ", ExactSpelling = true)]
        public static extern void Finish(IntPtr dof);
        [DllImport("dof64.dll", EntryPoint = "??1DOF@0@QEAA@XZ", ExactSpelling = true)]
        public static extern void Destroy(IntPtr dof);
      }
      '@

      # libdof appends "directoutputconfig" to the base path without a separator, a trailing backslash can't be passed
      # as argument because it would escape the closing quote
      if (-not $BasePath.EndsWith('\\')) {
        $BasePath += '\\'
      }

      $dof = [IntPtr]::Zero
      try {
        Add-Type -TypeDefinition $source
        # the dependencies (hidapi, libusb, ...) are next to libdof
        [VpsLibDof]::SetDllDirectory($DllFolder) | Out-Null
        [VpsLibDof]::ConfigSetBasePath([VpsLibDof]::ConfigGetInstance(), $BasePath)
        $dof = [System.Runtime.InteropServices.Marshal]::AllocHGlobal(4096)
        [VpsLibDof]::ZeroMemory($dof, [IntPtr]4096)
        [VpsLibDof]::Create($dof) | Out-Null
        [VpsLibDof]::Init($dof, '', $RomName)
        Send 'READY'
      }
      catch {
        Send ('ERR:' + $_.Exception.Message)
        exit 1
      }

      function Receive([string]$element, [int]$value) {
        $type = [sbyte][char]::ToUpper($element[0])
        [VpsLibDof]::DataReceive($dof, $type, [int]$element.Substring(1), $value)
      }

      try {
        while ($true) {
          $line = [Console]::In.ReadLine()
          if ($null -eq $line) {
            break
          }
          $duration, $elements = $line.Split(' ')
          $result = 'OK'
          try {
            foreach ($element in $elements) {
              $name, $value = $element.Split('=')
              Receive $name ([int]$value)
            }
            Start-Sleep -Milliseconds ([int]$duration)
          }
          catch {
            $result = 'ERR:' + $_.Exception.Message
          }
          finally {
            foreach ($element in $elements) {
              try {
                Receive $element.Split('=')[0] 0
              }
              catch {
                $result = 'ERR:' + $_.Exception.Message
              }
            }
          }
          Send $result
        }
      }
      finally {
        [VpsLibDof]::Finish($dof)
        [VpsLibDof]::Destroy($dof)
        [System.Runtime.InteropServices.Marshal]::FreeHGlobal($dof)
      }
      """;

  private final Process process;
  private final BlockingQueue<String> responses = new LinkedBlockingQueue<>();

  private DOFTestSession(@NonNull Process process) {
    this.process = process;
  }

  /**
   * A session of the DirectOutput Framework, the same as the B2S server starts.
   */
  @NonNull
  static DOFTestSession start(@NonNull String powershell, @NonNull File dllFile, @NonNull String romName) throws IOException {
    return start(powershell, "vpin-studio-dof-test.ps1", SCRIPT, List.of("-DllPath", dllFile.getAbsolutePath(), "-RomName", romName));
  }

  /**
   * A session of libdof, the same as the DOF plugin of VPX starts.
   *
   * @param basePath the folder with the "directoutputconfig" folder
   */
  @NonNull
  static DOFTestSession startLibDof(@NonNull String powershell, @NonNull File dllFile, @NonNull File basePath, @NonNull String romName) throws IOException {
    return start(powershell, "vpin-studio-libdof-test.ps1", LIBDOF_SCRIPT, List.of(
        "-DllFolder", dllFile.getAbsoluteFile().getParentFile().getAbsolutePath(),
        "-BasePath", basePath.getAbsolutePath(),
        "-RomName", romName));
  }

  @NonNull
  private static DOFTestSession start(@NonNull String powershell, @NonNull String scriptName, @NonNull String script, @NonNull List<String> args) throws IOException {
    File scriptFile = new File(System.getProperty("java.io.tmpdir"), scriptName);
    Files.writeString(scriptFile.toPath(), script);

    List<String> command = new ArrayList<>(List.of(powershell, "-NoProfile", "-NonInteractive", "-ExecutionPolicy", "Bypass", "-File", scriptFile.getAbsolutePath()));
    command.addAll(args);
    Process process = new ProcessBuilder(command).start();
    DOFTestSession session = new DOFTestSession(process);
    readLines(process.getInputStream(), session::onOutput, () -> session.responses.offer(EXITED));
    readLines(process.getErrorStream(), line -> LOG.warn("DOF test session stderr: {}", line), () -> {
    });

    String response = session.awaitResponse(STARTUP_TIMEOUT_MS);
    if (!READY.equals(response)) {
      session.close();
      throw new IOException(response == null ? "timeout" : response);
    }
    return session;
  }

  private static void readLines(@NonNull InputStream in, @NonNull Consumer<String> consumer, @NonNull Runnable onEnd) {
    Thread.ofVirtual().name("dof-test-session").start(() -> {
      try (BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
        reader.lines().forEach(consumer);
      }
      catch (Exception e) {
        LOG.debug("DOF test session output closed: {}", e.getMessage());
      }
      finally {
        onEnd.run();
      }
    });
  }

  private void onOutput(@NonNull String line) {
    if (line.startsWith(RESPONSE_PREFIX)) {
      responses.offer(line.substring(RESPONSE_PREFIX.length()));
    }
    else {
      LOG.info("DOF test session: {}", line);
    }
  }

  @Nullable
  private String awaitResponse(long timeoutMs) {
    try {
      return responses.poll(timeoutMs, TimeUnit.MILLISECONDS);
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      return null;
    }
  }

  boolean isAlive() {
    return process.isAlive();
  }

  /**
   * Activates the trigger for the given duration. The session must be closed if this fails, because a late response
   * would be mistaken for the one of the next call.
   */
  void fire(@NonNull DOFTrigger trigger, int durationMs) throws IOException {
    String elements = trigger.elements().entrySet().stream()
        .map(e -> e.getKey() + "=" + e.getValue())
        .collect(Collectors.joining(" "));
    OutputStream stdin = process.getOutputStream();
    stdin.write((durationMs + " " + elements + "\n").getBytes(StandardCharsets.UTF_8));
    stdin.flush();

    String response = awaitResponse(COMMAND_TIMEOUT_MS + durationMs);
    if (!OK.equals(response)) {
      throw new IOException(response == null ? "timeout" : response);
    }
  }

  /**
   * Lets the process finish the running test, switch off all outputs and exit, without waiting for it.
   */
  void closeInput() {
    try {
      process.getOutputStream().close();
    }
    catch (IOException e) {
      LOG.debug("DOF test session input already closed: {}", e.getMessage());
    }
  }

  void close() {
    closeInput();
    try {
      if (!process.waitFor(SHUTDOWN_TIMEOUT_MS, TimeUnit.MILLISECONDS)) {
        LOG.warn("DOF test session does not respond and is killed, outputs may still be active.");
        process.destroyForcibly();
      }
    }
    catch (InterruptedException e) {
      Thread.currentThread().interrupt();
    }
    LOG.info("Closed DOF test session");
  }
}
