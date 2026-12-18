package de.mephisto.vpin.connectors.mania.util;

public class DeleteAccountSQL {

  public static void main(String[] args) {
    int accountId = 1; // Replace with actual account ID
    System.out.println(generate(accountId));
  }

  public static String generate(int accountId) {
    StringBuilder sb = new StringBuilder();

    sb.append("SET @account_id = ").append(accountId).append(";\n");
    sb.append("SET @account_uuid = (SELECT UUID FROM mania_accounts WHERE Id = @account_id);\n");
    sb.append("\n");

    sb.append("-- 1. Delete highscores for this account\n");
    sb.append("DELETE FROM mania_highscores WHERE AccountId = @account_id;\n");
    sb.append("\n");

    sb.append("-- 2. Delete global ranking entry for this account\n");
    sb.append("DELETE FROM mania_global_ranking_list WHERE AccountId = @account_id;\n");
    sb.append("\n");

    sb.append("-- 4. Delete the account itself\n");
    sb.append("DELETE FROM mania_accounts WHERE Id = @account_id;\n");

    return sb.toString();
  }
}
