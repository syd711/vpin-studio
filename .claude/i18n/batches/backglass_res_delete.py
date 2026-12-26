# backglass manager: delete the .res file of VPX 10.9 tables
TITLE = "backglass_res_delete"
C = "backglassmanager/BackglassManagerController.java"
F = "../../../../../resources/de/mephisto/vpin/ui/backglassmanager/scene-directb2s-admin.fxml"

NEW_KEYS = [
    ("backglass.directb2s_admin.res_delete", "Delete .res File", ".res-Datei löschen", "Eliminar archivo .res", "Supprimer le fichier .res", "Elimina file .res", "Eliminar ficheiro .res"),
    ("backglass.directb2s_admin.res_delete_tooltip", "Deletes the .res file of the table, the B2S plugin of VPX 10.9 does not read it", "Löscht die .res-Datei des Tisches, das B2S-Plugin von VPX 10.9 liest sie nicht", "Elimina el archivo .res de la mesa, el plugin B2S de VPX 10.9 no lo lee", "Supprime le fichier .res de la table, le plugin B2S de VPX 10.9 ne le lit pas", "Elimina il file .res del tavolo, il plugin B2S di VPX 10.9 non lo legge", "Elimina o ficheiro .res da mesa, o plugin B2S do VPX 10.9 não o lê"),
    ("backglass.context_menu.res_delete", "Delete .res File…", ".res-Datei löschen…", "Eliminar archivo .res…", "Supprimer le fichier .res…", "Elimina file .res…", "Eliminar ficheiro .res…"),
    ("backglass.res_delete.unused", "The B2S plugin of VPX 10.9 does not read the file, the position of the backglass does not change.", "Das B2S-Plugin von VPX 10.9 liest die Datei nicht, die Position des Backglasses ändert sich nicht.", "El plugin B2S de VPX 10.9 no lee el archivo, la posición del backglass no cambia.", "Le plugin B2S de VPX 10.9 ne lit pas le fichier, la position du backglass ne change pas.", "Il plugin B2S di VPX 10.9 non legge il file, la posizione del backglass non cambia.", "O plugin B2S do VPX 10.9 não lê o ficheiro, a posição do backglass não muda."),
    ("backglass.res_delete.used", "The B2S plugin is not enabled for this table, so the B2S server may still use the file to position the backglass.", "Das B2S-Plugin ist für diesen Tisch nicht aktiviert, der B2S-Server verwendet die Datei daher möglicherweise noch zur Positionierung des Backglasses.", "El plugin B2S no está activado para esta mesa, por lo que el servidor B2S puede seguir usando el archivo para posicionar el backglass.", "Le plugin B2S n'est pas activé pour cette table, le serveur B2S peut donc encore utiliser le fichier pour positionner le backglass.", "Il plugin B2S non è attivato per questo tavolo, quindi il server B2S potrebbe ancora usare il file per posizionare il backglass.", "O plugin B2S não está ativado para esta mesa, pelo que o servidor B2S pode ainda usar o ficheiro para posicionar o backglass."),
    ("backglass.res_delete.failed", "The .res file could not be deleted, see the server log for details.", "Die .res-Datei konnte nicht gelöscht werden, Details stehen im Server-Log.", "No se ha podido eliminar el archivo .res, consulte el registro del servidor.", "Le fichier .res n'a pas pu être supprimé, consultez le journal du serveur.", "Impossibile eliminare il file .res, consultare il log del server.", "Não foi possível eliminar o ficheiro .res, consulte o registo do servidor."),
]

R = [
    (C, "import de.mephisto.vpin.ui.tables.panels.PlayButtonController;\n", "import de.mephisto.vpin.ui.tables.ResFileSupport;\nimport de.mephisto.vpin.ui.tables.panels.PlayButtonController;\n"),
    (C, "  private SplitMenuButton resBtn;\n", "  private SplitMenuButton resBtn;\n\n  @FXML\n  private Button resDeleteBtn;\n"),
    (C, "  @FXML\n  protected void onTableDataManager(", """  /**
   * Only offered for VPX 10.9, where the .res file is usually a leftover of an older version.
   */
  @FXML
  private void onResDelete(ActionEvent e) {
    GameRepresentation game = getGameFromSelection();
    if (game == null || game.getResPath() == null) {
      return;
    }
    // the B2S server still reads the file if the plugin is disabled
    ResFileSupport.checkIgnored(game, ignored -> {
      Optional<ButtonType> result = WidgetFactory.showConfirmation(Studio.stage, Messages.get("msg.delete_res_for_table", game.getGameDisplayName()),
          game.getResPath(), Messages.get(ignored ? "backglass.res_delete.unused" : "backglass.res_delete.used"), Messages.get("backglass.directb2s_admin.res_delete"));
      if (result.isEmpty() || !result.get().equals(ButtonType.OK)) {
        return;
      }
      JFXFuture.supplyAsync(() -> {
        client.getResService().delete(game.getId());
        GameRepresentation updated = client.getGameService().getGame(game.getId());
        return updated == null || updated.getResPath() == null;
      }).thenAcceptLater(deleted -> {
        // reloads the backglass too
        EventManager.getInstance().notifyTableChange(game.getId(), null);
        if (!deleted) {
          WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), Messages.get("backglass.res_delete.failed"));
        }
      }).onErrorLater(ex -> {
        LOG.error("Failed to delete the .res file of \\"{}\\": {}", game.getGameDisplayName(), ex.getMessage());
        WidgetFactory.showAlert(Studio.stage, Messages.get("common.error"), ex.getMessage());
      });
    });
  }

  @FXML
  protected void onTableDataManager("""),
    (C, "    resBtn.managedProperty().bindBidirectional(resBtn.visibleProperty());\n", "    resBtn.managedProperty().bindBidirectional(resBtn.visibleProperty());\n    resDeleteBtn.managedProperty().bindBidirectional(resDeleteBtn.visibleProperty());\n"),
    (C, "    resBtn.setVisible(Features.RES_EDITOR);\n", "    resBtn.setVisible(Features.RES_EDITOR);\n    resDeleteBtn.setVisible(false);\n"),
    (C, "    ContextMenus.section(menu, backgroundMenu, dmdMenu, dmdPositionItem, resMenu);\n", """    MenuItem resDeleteItem = null;
    if (isResDeleteAvailable(b2sEmulator)) {
      resDeleteItem = ContextMenus.danger(Messages.get("backglass.context_menu.res_delete"), "mdi2d-delete-outline", null, () -> onResDelete(null));
      resDeleteItem.setDisable(!hasGame || !isTableResFile(model.getResPath()));
    }
    ContextMenus.section(menu, backgroundMenu, dmdMenu, dmdPositionItem, resMenu, resDeleteItem);
"""),
    (C, "    refreshResButton(model);\n    this.dmdPositionBtn", "    refreshResButton(model);\n    this.resDeleteBtn.setDisable(true);\n    this.dmdPositionBtn"),
    (C, "        resBtn.setDisable(emulator.isFxEmulator());\n", "        resBtn.setDisable(emulator.isFxEmulator());\n        resDeleteBtn.setDisable(game.getResPath() == null);\n"),
    (C, "    resBtn.setVisible(isResEditorAvailable(emulator));\n", "    resBtn.setVisible(isResEditorAvailable(emulator));\n    resDeleteBtn.setVisible(isResDeleteAvailable(emulator));\n"),
    (C, "  private void setMatchingTableActionsDisabled(", """  /**
   * Replaces the editor for VPX 10.9, to delete the files that are left over from an older version.
   */
  private static boolean isResDeleteAvailable(@Nullable GameEmulatorRepresentation emulator) {
    return emulator != null && emulator.isVpx109Emulator();
  }

  /**
   * The screen res file of a backglass may also be a ScreenRes.txt in a sub folder, which is not deleted.
   */
  private static boolean isTableResFile(@Nullable String path) {
    return path != null && Strings.CI.endsWith(path, ".res");
  }

  private void setMatchingTableActionsDisabled("""),
    (F, """                                    <Tooltip text="%backglass.directb2s_admin.open_res_editor" />
                                 </tooltip>
                              </SplitMenuButton>
""", """                                    <Tooltip text="%backglass.directb2s_admin.open_res_editor" />
                                 </tooltip>
                              </SplitMenuButton>
                              <Button fx:id="resDeleteBtn" disable="true" mnemonicParsing="false" onAction="#onResDelete" styleClass="sm-danger-button" text="%backglass.directb2s_admin.res_delete">
                                 <graphic>
                                    <FontIcon iconLiteral="mdi2d-delete-outline" iconSize="18" />
                                 </graphic>
                                 <tooltip>
                                    <Tooltip text="%backglass.directb2s_admin.res_delete_tooltip" />
                                 </tooltip>
                              </Button>
"""),
]
