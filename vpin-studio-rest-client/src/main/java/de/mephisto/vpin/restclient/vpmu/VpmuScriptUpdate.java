package de.mephisto.vpin.restclient.vpmu;

/**
 * The result of the update of an old table script.
 *
 * @param scriptFile the .vbs file with the new script, VPX runs it instead of the script of the table
 * @param backupFile the copy of the former .vbs file, null if the table had none
 */
public record VpmuScriptUpdate(String scriptFile, String backupFile) {
}
