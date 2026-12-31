# Redesigned table upload dialog: new keys, changed texts and keys nobody uses anymore.
import re
from vpmu import append

P = "tables.table_upload."
UI = [(P + r[0],) + r[1:] for r in [
    ("what_should_happen", "WHAT SHOULD HAPPEN?", "WAS SOLL PASSIEREN?", "¿QUÉ DEBE PASAR?", "QUE FAUT-IL FAIRE ?", "COSA DEVE SUCCEDERE?", "O QUE DEVE ACONTECER?"),
    ("selected_table", "Selected table:", "Ausgewählter Tisch:", "Mesa seleccionada:", "Table sélectionnée :", "Tavolo selezionato:", "Mesa selecionada:"),
    ("section_found", "FOUND IN THE UPLOAD", "IM UPLOAD GEFUNDEN", "ENCONTRADO EN LA SUBIDA", "TROUVÉ DANS L'ENVOI", "TROVATO NEL CARICAMENTO", "ENCONTRADO NO ENVIO"),
    ("row_table_file", "Table file", "Tischdatei", "Archivo", "Fichier", "File", "Ficheiro"),
    ("row_vps_entry", "VPS entry", "VPS-Eintrag", "Entrada VPS", "Entrée VPS", "Voce VPS", "Entrada VPS"),
    ("row_vps_version", "VPS version", "VPS-Version", "Versión VPS", "Version VPS", "Versione VPS", "Versão VPS"),
    ("row_readme",) + ("README",) * 6,
    ("row_assets", "Assets", "Assets", "Recursos", "Ressources", "Asset", "Recursos"),
    ("not_an_archive", "Not an archive", "Kein Archiv", "No es un archivo comprimido", "Pas une archive", "Non è un archivio", "Não é um arquivo comprimido"),
    ("no_assets_in_archive", "None in archive", "Keine im Archiv", "Ninguno en el archivo", "Aucune dans l'archive", "Nessuno nell'archivio", "Nenhum no arquivo"),
    ("vps_match_kept", "Kept", "Beibehalten", "Se mantiene", "Conservée", "Mantenuta", "Mantida"),
    ("vps_match_current", "Current", "Aktuell", "Actual", "Actuelle", "Attuale", "Atual"),
    ("vps_match_current_tooltip", "The VPS entry of the selected table. The auto-match checks it with the uploaded file and may change it.", "Der VPS-Eintrag des ausgewählten Tisches. Die automatische Zuordnung prüft ihn anhand der hochgeladenen Datei und kann ihn ändern.", "La entrada de VPS de la mesa seleccionada. La asignación automática la comprueba con el archivo subido y puede cambiarla.", "L'entrée VPS de la table sélectionnée. L'association automatique la vérifie avec le fichier envoyé et peut la modifier.", "La voce VPS del tavolo selezionato. L'abbinamento automatico la verifica con il file caricato e può modificarla.", "A entrada VPS da mesa selecionada. A associação automática verifica-a com o ficheiro enviado e pode alterá-la."),
    ("vps_version_kept", "Keeps the version of the selected table", "Behält die Version des ausgewählten Tisches", "Mantiene la versión de la mesa seleccionada", "Conserve la version de la table sélectionnée", "Mantiene la versione del tavolo selezionato", "Mantém a versão da mesa selecionada"),
    ("filter", "Filter…", "Filtern…", "Filtrar…", "Filtrer…", "Filtra…", "Filtrar…"),
    ("filter_excluded", "Filter… ({0} excluded)", "Filtern… ({0} ausgeschlossen)", "Filtrar… (excluidos: {0})", "Filtrer… (exclusions : {0})", "Filtra… (esclusi: {0})", "Filtrar… (excluídos: {0})"),
    ("options_add", "OPTIONS FOR THE NEW TABLE", "OPTIONEN FÜR DEN NEUEN TISCH", "OPCIONES PARA LA MESA NUEVA", "OPTIONS DE LA NOUVELLE TABLE", "OPZIONI PER IL NUOVO TAVOLO", "OPÇÕES PARA A NOVA MESA"),
    ("options_replace", "OPTIONS FOR REPLACING", "OPTIONEN FÜR DAS ERSETZEN", "OPCIONES PARA REEMPLAZAR", "OPTIONS DE REMPLACEMENT", "OPZIONI PER LA SOSTITUZIONE", "OPÇÕES PARA SUBSTITUIR"),
    ("options_clone", "OPTIONS FOR THE CLONE", "OPTIONEN FÜR DEN KLON", "OPCIONES PARA EL CLON", "OPTIONS DU CLONE", "OPZIONI PER IL CLONE", "OPÇÕES PARA O CLONE"),
    ("section_extras", "ALSO SET UP", "AUSSERDEM EINRICHTEN", "CONFIGURAR TAMBIÉN", "CONFIGURER AUSSI", "CONFIGURA ANCHE", "CONFIGURAR TAMBÉM"),
    ("summary_empty", "Select or drop a table or archive file to continue.", "Wählen oder ziehen Sie eine Tisch- oder Archivdatei hierher, um fortzufahren.", "Selecciona o arrastra un archivo de mesa o comprimido para continuar.", "Sélectionnez ou déposez un fichier de table ou une archive pour continuer.", "Seleziona o trascina un file del tavolo o un archivio per continuare.", "Selecione ou arraste um ficheiro de mesa ou arquivo para continuar."),
    ("target_none", "Target: –", "Ziel: –", "Destino: –", "Cible : –", "Destinazione: –", "Destino: –"),
    ("enable_plugins", "Enable required VPX plugins", "Benötigte VPX-Plugins aktivieren", "Activar los plugins de VPX necesarios", "Activer les plugins VPX requis", "Attiva i plugin VPX necessari", "Ativar os plugins VPX necessários"),
    ("enable_plugins_named", "Enable VPX plugins: {0}", "VPX-Plugins aktivieren: {0}", "Activar plugins de VPX: {0}", "Activer les plugins VPX : {0}", "Attiva plugin VPX: {0}", "Ativar plugins VPX: {0}"),
    ("hint_no_file", "Available once a file is selected.", "Verfügbar, sobald eine Datei ausgewählt ist.", "Disponible al seleccionar un archivo.", "Disponible dès qu'un fichier est sélectionné.", "Disponibile dopo aver selezionato un file.", "Disponível depois de selecionar um ficheiro."),
    ("hint_vpx_only", "Only for .vpx tables.", "Nur für .vpx-Tische.", "Solo para mesas .vpx.", "Uniquement pour les tables .vpx.", "Solo per tavoli .vpx.", "Apenas para mesas .vpx."),
    ("hint_subfolder_required", "Required by the emulator or the file layout of the archive.", "Für den Emulator oder das Dateilayout des Archivs erforderlich.", "Lo requiere el emulador o la estructura del archivo.", "Requis par l'émulateur ou la structure de l'archive.", "Richiesto dall'emulatore o dalla struttura dell'archivio.", "Exigido pelo emulador ou pela estrutura do arquivo."),
    ("hint_rename_folder_shared", "Only if a VPX table is the only one in its folder.", "Nur wenn ein VPX-Tisch der einzige in seinem Ordner ist.", "Solo si una mesa VPX es la única de su carpeta.", "Uniquement si une table VPX est seule dans son dossier.", "Solo se un tavolo VPX è l'unico nella sua cartella.", "Apenas se uma mesa VPX for a única na sua pasta."),
    ("hint_rom_version", "Only for VPX 10.8.1 or newer.", "Nur für VPX 10.8.1 oder neuer.", "Solo para VPX 10.8.1 o posterior.", "Uniquement pour VPX 10.8.1 ou plus récent.", "Solo per VPX 10.8.1 o successivo.", "Apenas para VPX 10.8.1 ou mais recente."),
    ("hint_rom_clone", "Clones always get their own copies.", "Klone bekommen immer eigene Kopien.", "Los clones siempre reciben sus propias copias.", "Les clones reçoivent toujours leurs propres copies.", "I cloni ricevono sempre le proprie copie.", "Os clones recebem sempre as suas próprias cópias."),
    ("hint_rom_subfolder", "Needs its own subfolder. The shared VPinMAME folder is used instead.", "Braucht einen eigenen Unterordner. Stattdessen wird der gemeinsame VPinMAME-Ordner verwendet.", "Necesita su propia subcarpeta. En su lugar se usa la carpeta compartida de VPinMAME.", "Nécessite son propre sous-dossier. Le dossier VPinMAME partagé est utilisé à la place.", "Richiede una sottocartella dedicata. Viene usata la cartella VPinMAME condivisa.", "Precisa de uma subpasta própria. Em alternativa, é usada a pasta partilhada do VPinMAME."),
    ("hint_rom_not_shared", "The emulator has no shared VPinMAME folder.", "Der Emulator hat keinen gemeinsamen VPinMAME-Ordner.", "El emulador no tiene una carpeta compartida de VPinMAME.", "L'émulateur n'a pas de dossier VPinMAME partagé.", "L'emulatore non ha una cartella VPinMAME condivisa.", "O emulador não tem uma pasta partilhada do VPinMAME."),
    ("hint_rom_replace", "The selected table has no ROM folder of its own.", "Der ausgewählte Tisch hat keinen eigenen ROM-Ordner.", "La mesa seleccionada no tiene su propia carpeta de ROM.", "La table sélectionnée n'a pas son propre dossier de ROM.", "Il tavolo selezionato non ha una propria cartella ROM.", "A mesa selecionada não tem uma pasta de ROM própria."),
    ("hint_medias_archive", "Only for archives with a medias folder.", "Nur für Archive mit einem medias-Ordner.", "Solo para archivos con una carpeta medias.", "Uniquement pour les archives avec un dossier medias.", "Solo per archivi con una cartella medias.", "Apenas para arquivos com uma pasta medias."),
    ("hint_medias_missing", "No medias folder in this archive.", "Kein medias-Ordner in diesem Archiv.", "No hay carpeta medias en este archivo.", "Pas de dossier medias dans cette archive.", "Nessuna cartella medias in questo archivio.", "Sem pasta medias neste arquivo."),
    ("hint_medias_emulator", "The emulator has no media folder, the medias folder of the table is used.", "Der Emulator hat keinen Medienordner, der medias-Ordner des Tisches wird verwendet.", "El emulador no tiene carpeta de medios, se usa la carpeta medias de la mesa.", "L'émulateur n'a pas de dossier de médias, le dossier medias de la table est utilisé.", "L'emulatore non ha una cartella dei media, viene usata la cartella medias del tavolo.", "O emulador não tem pasta de multimédia, é usada a pasta medias da mesa."),
    ("hint_plugins_archive", "Can only be checked for archives.", "Kann nur für Archive geprüft werden.", "Solo se puede comprobar en archivos comprimidos.", "Ne peut être vérifié que pour les archives.", "Verificabile solo per gli archivi.", "Só pode ser verificado em arquivos comprimidos."),
    ("hint_plugins_version", "Only for VPX 10.9 or newer.", "Nur für VPX 10.9 oder neuer.", "Solo para VPX 10.9 o posterior.", "Uniquement pour VPX 10.9 ou plus récent.", "Solo per VPX 10.9 o successivo.", "Apenas para VPX 10.9 ou mais recente."),
    ("hint_plugins_none", "No disabled plugins are needed.", "Es werden keine deaktivierten Plugins benötigt.", "No se necesitan plugins desactivados.", "Aucun plugin désactivé n'est requis.", "Non servono plugin disattivati.", "Não são necessários plugins desativados."),
    ("hint_plugins_checking", "Checking the plugins…", "Plugins werden geprüft…", "Comprobando los plugins…", "Vérification des plugins…", "Verifica dei plugin…", "A verificar os plugins…"),
    ("hint_plugins_unknown", "The plugin settings of VPX could not be read.", "Die Plugin-Einstellungen von VPX konnten nicht gelesen werden.", "No se pudieron leer los ajustes de plugins de VPX.", "Les réglages des plugins de VPX n'ont pas pu être lus.", "Impossibile leggere le impostazioni dei plugin di VPX.", "Não foi possível ler as definições dos plugins do VPX."),
]]

CHANGED = {P + r[0]: r[1:] for r in [
    ("copy_shared_rom_files_hint", "Copied from the shared VPinMAME folder.", "Kopiert aus dem gemeinsamen VPinMAME-Ordner.", "Se copian de la carpeta compartida de VPinMAME.", "Copiées depuis le dossier VPinMAME partagé.", "Copiate dalla cartella VPinMAME condivisa.", "Copiadas da pasta partilhada do VPinMAME."),
    ("import_medias", "Import the table media into {0}", "Medien des Tisches in {0} importieren", "Importar los medios de la mesa en {0}", "Importer les médias de la table dans {0}", "Importa i media del tavolo in {0}", "Importar a multimédia da mesa para {0}"),
    ("import_medias_hint", "Copied from the medias folder in the archive.", "Kopiert aus dem medias-Ordner im Archiv.", "Se copian de la carpeta medias del archivo.", "Copiés depuis le dossier medias de l'archive.", "Copiati dalla cartella medias dell'archivio.", "Copiada da pasta medias do arquivo."),
    ("enable_plugins_hint", "Applies to all tables of this installation. VPX must not be running.", "Gilt für alle Tische dieser Installation. VPX darf dabei nicht laufen.", "Se aplica a todas las mesas de esta instalación. VPX no debe estar en ejecución.", "S'applique à toutes les tables de cette installation. VPX ne doit pas être en cours d'exécution.", "Vale per tutti i tavoli di questa installazione. VPX non deve essere in esecuzione.", "Aplica-se a todas as mesas desta instalação. O VPX não pode estar em execução."),
]}
REMOVED = [P + k for k in ("fact_vps_match", "bundled_assets", "subfolder_description", "subfolder_shared_hint")]

if __name__ == "__main__":
    for i, lang in enumerate(["", "_de", "_es", "_fr", "_it", "_pt"]):
        path = "vpin-studio-commons/src/main/resources/de/mephisto/vpin/ui/messages/messages%s.properties" % lang
        raw = open(path, "rb").read().decode("utf-8")
        for key, values in CHANGED.items():
            raw, n = re.subn(r"(?m)^%s=[^\r\n]*" % re.escape(key), lambda m: key + "=" + values[i], raw)
            assert n == 1, (lang, key, n)
        for key in REMOVED:
            raw, n = re.subn(r"(?m)^%s=[^\r\n]*\r?\n" % re.escape(key), "", raw)
            print(lang, key, n)
        open(path, "wb").write(raw.encode("utf-8"))
        append(path, UI, i + 1, False)
