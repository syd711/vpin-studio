package de.mephisto.vpin.connectors.mania.util;

public class DeleteCabinetSQL {

  public static void main(String[] args) {
    int cabinetId = 358; // Replace with actual cabinet ID
    System.out.println(generate(cabinetId));
  }

  public static String generate(int cabinetId) {
    StringBuilder sb = new StringBuilder();

    sb.append("SET @cabinet_id = ").append(cabinetId).append(";\n");
    sb.append("SET @cabinet_uuid = (SELECT UUID FROM mania_cabinets WHERE Id = @cabinet_id);\n");
    sb.append("-- 1. Delete highscores for all accounts in this cabinet\n");
    sb.append("DELETE FROM mania_highscores WHERE accountId IN (SELECT Id FROM mania_accounts WHERE CabinetId = @cabinet_id);\n");
    sb.append("\n");

    sb.append("-- 2. Delete global ranking entries for all accounts in this cabinet\n");
    sb.append("DELETE FROM mania_global_ranking_list WHERE AccountId IN (SELECT Id FROM mania_accounts WHERE CabinetId = @cabinet_id);\n");
    sb.append("\n");

    sb.append("-- 3. Delete accounts\n");
    sb.append("DELETE FROM mania_accounts WHERE CabinetId = @cabinet_id;\n");
    sb.append("\n");

    sb.append("-- 4. Delete scoreboard items for all scoreboards in this cabinet\n");
    sb.append("DELETE FROM mania_scoreboard_items WHERE ScoreboardId IN (SELECT Id FROM mania_scoreboards WHERE CabinetId = @cabinet_id);\n");
    sb.append("\n");

    sb.append("-- 5. Delete scoreboards\n");
    sb.append("DELETE FROM mania_scoreboards WHERE CabinetId = @cabinet_id;\n");
    sb.append("\n");

    sb.append("-- 6. Delete contacts\n");
    sb.append("DELETE FROM mania_contacts WHERE CabinetUuid1 = @cabinet_uuid OR CabinetUuid2 = @cabinet_uuid;\n");
    sb.append("\n");

    sb.append("-- 7. Delete the cabinet itself\n");
    sb.append("DELETE FROM mania_cabinets WHERE Id = @cabinet_id;\n");

    return sb.toString();
  }
}