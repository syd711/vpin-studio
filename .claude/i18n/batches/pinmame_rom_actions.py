# "Table ROM Settings" of the PinMAME sidebar section: ROM file, delete actions, folder button.
# MessageFormat (doubled '') only for the texts with {n}.
S = "tables.tables_sidebar_mame."

UI = [
    ("tables.tables_sidebar.open_rom_folder", "Open ROM Folder", "ROM-Ordner öffnen", "Abrir carpeta de ROMs", "Ouvrir le dossier des ROMs", "Apri cartella ROM", "Abrir pasta de ROMs"),
    (S + "rom_file", "ROM File:", "ROM-Datei:", "Archivo ROM:", "Fichier ROM :", "File ROM:", "Ficheiro ROM:"),
    (S + "rom_file_missing", "ROM file not found: {0}", "ROM-Datei nicht gefunden: {0}", "Archivo ROM no encontrado: {0}", "Fichier ROM introuvable : {0}", "File ROM non trovato: {0}", "Ficheiro ROM não encontrado: {0}"),
    (S + "delete_rom", "Delete ROM file", "ROM-Datei löschen", "Eliminar archivo ROM", "Supprimer le fichier ROM", "Elimina file ROM", "Eliminar ficheiro ROM"),
    (S + "delete_alias", "Delete ROM alias", "ROM-Alias löschen", "Eliminar alias de ROM", "Supprimer l'alias ROM", "Elimina alias ROM", "Eliminar alias de ROM"),
    (S + "delete_nvoffset", "Remove NVOffset from the table script", "NVOffset aus dem Tisch-Skript entfernen", "Quitar NVOffset del script de la mesa", "Retirer NVOffset du script de la table", "Rimuovi NVOffset dallo script del tavolo", "Remover NVOffset do script da mesa"),
    ("msg.delete_rom_file", "Delete the ROM \"{0}\"?", "ROM \"{0}\" löschen?", "¿Eliminar la ROM \"{0}\"?", "Supprimer la ROM \"{0}\" ?", "Eliminare la ROM \"{0}\"?", "Eliminar a ROM \"{0}\"?"),
    ("msg.delete_rom_alias", "Delete the ROM alias \"{0}\"?", "ROM-Alias \"{0}\" löschen?", "¿Eliminar el alias de ROM \"{0}\"?", "Supprimer l''alias ROM \"{0}\" ?", "Eliminare l''alias ROM \"{0}\"?", "Eliminar o alias de ROM \"{0}\"?"),
    ("msg.delete_rom_alias_hint", "The table then needs a ROM named \"{0}\" instead of \"{1}\".", "Der Tisch benötigt dann ein ROM mit dem Namen \"{0}\" statt \"{1}\".", "La mesa necesitará entonces una ROM llamada \"{0}\" en lugar de \"{1}\".", "La table aura alors besoin d''une ROM nommée \"{0}\" au lieu de \"{1}\".", "Il tavolo richiederà quindi una ROM chiamata \"{0}\" invece di \"{1}\".", "A mesa passará a precisar de uma ROM chamada \"{0}\" em vez de \"{1}\"."),
    ("msg.delete_nvoffset", "Remove the NVOffset {0} from the script of \"{1}\"?", "NVOffset {0} aus dem Skript von \"{1}\" entfernen?", "¿Quitar el NVOffset {0} del script de \"{1}\"?", "Retirer le NVOffset {0} du script de \"{1}\" ?", "Rimuovere l''NVOffset {0} dallo script di \"{1}\"?", "Remover o NVOffset {0} do script de \"{1}\"?"),
    ("dialog.delete_nvoffset_hint", "The table then shares its highscores with all other tables that use the same ROM without an NVOffset.", "Der Tisch teilt seine Highscores dann mit allen anderen Tischen, die dasselbe ROM ohne NVOffset verwenden.", "La mesa compartirá entonces sus puntuaciones con todas las demás mesas que usan la misma ROM sin NVOffset.", "La table partagera alors ses scores avec toutes les autres tables utilisant la même ROM sans NVOffset.", "Il tavolo condividerà quindi i punteggi con tutti gli altri tavoli che usano la stessa ROM senza NVOffset.", "A mesa passará a partilhar as pontuações com todas as outras mesas que usam a mesma ROM sem NVOffset."),
    ("msg.also_used_by_tables", "Also used by {0} other table(s): {1}", "Wird auch von {0} anderen Tisch(en) verwendet: {1}", "También lo usan otras {0} mesa(s): {1}", "Également utilisé par {0} autre(s) table(s) : {1}", "Usato anche da altri {0} tavoli: {1}", "Também usado por {0} outra(s) mesa(s): {1}"),
    ("msg.deletion_failed", "Deletion failed: {0}", "Löschen fehlgeschlagen: {0}", "Error al eliminar: {0}", "Échec de la suppression : {0}", "Eliminazione non riuscita: {0}", "Falha ao eliminar: {0}"),
]


def append(path, rows, column):
    raw = open(path, "rb").read()
    nl = b"\r\n" if b"\r\n" in raw else b"\n"
    for r in rows:
        if ("\n%s=" % r[0]).encode() in raw:
            print("exists:", path[-20:], r[0])
    text = "".join("%s=%s\n" % (r[0], r[column]) for r in rows if ("\n%s=" % r[0]).encode() not in raw)
    if not raw.endswith(b"\n"):
        raw += nl
    open(path, "wb").write(raw + text.encode("utf-8").replace(b"\n", nl))


if __name__ == "__main__":
    for i, lang in enumerate(["", "_de", "_es", "_fr", "_it", "_pt"]):
        append("vpin-studio-commons/src/main/resources/de/mephisto/vpin/ui/messages/messages%s.properties" % lang, UI, i + 1)
