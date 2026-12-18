package de.mephisto.vpin.connectors.mania.util;

import org.apache.commons.io.FileUtils;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

public class DeleteCabinetsSQL {

  public static void main(String[] args) throws IOException {
    List<Integer> cabinetIds = Arrays.asList(525,
        526,
        530,
        532,
        533,
        545,
        546,
        554,
        555,
        563,
        567,
        569,
        570,
        575,
        576,
        577,
        588); // Replace with actual cabinet IDs
    String generate = generate(cabinetIds);
    new File("delete.sql").delete();
    FileUtils.write(new File("delete.sql"), generate, StandardCharsets.UTF_8);
  }

  public static String generate(List<Integer> cabinetIds) {
    StringBuilder sb = new StringBuilder();
    for (int cabinetId : cabinetIds) {
      sb.append("-- Cabinet ").append(cabinetId).append("\n");
      sb.append(DeleteCabinetSQL.generate(cabinetId));
      sb.append("\n");
    }
    return sb.toString();
  }
}