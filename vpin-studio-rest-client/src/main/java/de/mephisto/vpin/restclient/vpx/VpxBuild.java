package de.mephisto.vpin.restclient.vpx;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * The Windows builds of VPX. Up to 10.8 the default build is the DX9 one (VPinballX64.exe). The default build of 10.9 is
 * the player without the Windows editor (VPinballX_BGFX64.exe), the "Legacy" builds still have the editor.
 */
public enum VpxBuild {
  DX9_X64, DX9_X86, BGFX_X64, LEGACY_BGFX_X64, LEGACY_BGFX_X86, GL_X64, GL_X86;

  /**
   * @param exeName      the name of the VPX executable
   * @param legacyEditor true if the installation has the Windows editor, the BGFX builds have the same executable name
   */
  @NonNull
  public static VpxBuild ofExecutable(@NonNull String exeName, boolean legacyEditor) {
    String name = exeName.toLowerCase(Locale.ROOT);
    boolean x64 = name.contains("64");
    if (name.contains("_bgfx")) {
      return x64 ? (legacyEditor ? LEGACY_BGFX_X64 : BGFX_X64) : LEGACY_BGFX_X86;
    }
    if (name.contains("_gl")) {
      return x64 ? GL_X64 : GL_X86;
    }
    return x64 ? DX9_X64 : DX9_X86;
  }

  /**
   * @return the artifact of this build, e.g. "VPinballX-Legacy_GL-10.9.0-7468-24fe1d6c7-windows-x64-Release.zip", null
   * if the release has none
   */
  @Nullable
  public String selectArtifact(@NonNull List<String> artifacts) {
    return artifacts.stream().filter(this::matches).findFirst().orElse(null);
  }

  /**
   * @param build the installed build, null if unknown
   * @return the artifact of the build, else the 64 bit default build of the release, null if it has none
   */
  @Nullable
  public static String selectArtifact(@Nullable VpxBuild build, @NonNull List<String> artifacts) {
    return Stream.of(Optional.ofNullable(build), Optional.of(DX9_X64), Optional.of(BGFX_X64))
        .flatMap(Optional::stream)
        .map(b -> b.selectArtifact(artifacts))
        .filter(Objects::nonNull)
        .findFirst().orElse(null);
  }

  private boolean matches(@NonNull String artifact) {
    String name = artifact.toLowerCase(Locale.ROOT);
    if (!name.contains(name().endsWith("X86") ? "x86" : "x64")) {
      return false;
    }
    boolean gl = name.contains("_gl");
    boolean bgfx = name.contains("_bgfx");
    boolean legacy = name.contains("legacy");
    return switch (this) {
      case GL_X64, GL_X86 -> gl;
      case LEGACY_BGFX_X64, LEGACY_BGFX_X86 -> bgfx;
      // "VPinballX-10.9.0-…", older releases have a separate BGFX artifact
      case BGFX_X64 -> !legacy && (bgfx || (!gl && name.contains("-windows-")));
      case DX9_X64, DX9_X86 -> name.contains("_dx9") || (!gl && !bgfx && !name.contains("-windows-"));
    };
  }
}
