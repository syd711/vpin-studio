# VPMU: component, VPX plugin and ROM creation. MessageFormat (doubled '') only for the texts with {n}.
T = "tables.vpmu."
P = "components.vpx.plugins.vpmu."
S = "vpmu."

UI = [
    ("components.components.vpmu", "VPMU", "VPMU", "VPMU", "VPMU", "VPMU", "VPMU"),
    ("components.vpmu.open_folder", "Open VPMU installation folder", "VPMU-Installationsordner öffnen", "Abrir la carpeta de instalación de VPMU", "Ouvrir le dossier d'installation de VPMU", "Apri la cartella di installazione di VPMU", "Abrir a pasta de instalação do VPMU"),
    ("components.vpmu.vpx_plugins", "VPX Plugin", "VPX-Plugin", "Plugin de VPX", "Plugin VPX", "Plugin VPX", "Plugin do VPX"),
    ("components.vpmu.hint", "VPMU creates ROMs of newer machines (e.g. Stern SPIKE) from the software of the manufacturer. Use \"Create ROM…\" in the PinMAME section of a table.",
     "VPMU erstellt ROMs neuerer Flipper (z. B. Stern SPIKE) aus der Software des Herstellers. Verwenden Sie \"ROM erstellen…\" im Abschnitt PinMAME eines Tisches.",
     "VPMU crea ROMs de máquinas más nuevas (p. ej. Stern SPIKE) a partir del software del fabricante. Use \"Crear ROM…\" en la sección PinMAME de una mesa.",
     "VPMU crée des ROMs de flippers récents (p. ex. Stern SPIKE) à partir du logiciel du fabricant. Utilisez « Créer la ROM… » dans la section PinMAME d'une table.",
     "VPMU crea ROM di flipper più recenti (ad es. Stern SPIKE) dal software del produttore. Usa \"Crea ROM…\" nella sezione PinMAME di un tavolo.",
     "O VPMU cria ROMs de máquinas mais recentes (p. ex. Stern SPIKE) a partir do software do fabricante. Use \"Criar ROM…\" na secção PinMAME de uma mesa."),
    ("components.vpmu.hint_plugin", "Most of these ROMs need the VPMU plugin of VPX 10.9. Install and enable it for each emulator in \"Visual Pinball → Plugins\".",
     "Die meisten dieser ROMs benötigen das VPMU-Plugin von VPX 10.9. Installieren und aktivieren Sie es für jeden Emulator unter \"Visual Pinball → Plugins\".",
     "La mayoría de estas ROMs necesitan el plugin VPMU de VPX 10.9. Instálelo y actívelo para cada emulador en \"Visual Pinball → Plugins\".",
     "La plupart de ces ROMs nécessitent le plugin VPMU de VPX 10.9. Installez-le et activez-le pour chaque émulateur dans « Visual Pinball → Plugins ».",
     "La maggior parte di queste ROM richiede il plugin VPMU di VPX 10.9. Installalo e attivalo per ogni emulatore in \"Visual Pinball → Plugin\".",
     "A maioria destas ROMs precisa do plugin VPMU do VPX 10.9. Instale-o e ative-o para cada emulador em \"Visual Pinball → Plugins\"."),
    (P + "description", "Plays the ROMs of newer machines, e.g. Stern SPIKE 2, Chicago Gaming or Spooky Pinball. All other ROMs are still played by the PinMAME plugin.",
     "Spielt die ROMs neuerer Flipper, z. B. Stern SPIKE 2, Chicago Gaming oder Spooky Pinball. Alle anderen ROMs spielt weiterhin das PinMAME-Plugin.",
     "Ejecuta las ROMs de máquinas más nuevas, p. ej. Stern SPIKE 2, Chicago Gaming o Spooky Pinball. El plugin PinMAME sigue ejecutando todas las demás.",
     "Exécute les ROMs de flippers récents, p. ex. Stern SPIKE 2, Chicago Gaming ou Spooky Pinball. Le plugin PinMAME exécute toujours toutes les autres.",
     "Esegue le ROM di flipper più recenti, ad es. Stern SPIKE 2, Chicago Gaming o Spooky Pinball. Tutte le altre ROM sono ancora eseguite dal plugin PinMAME.",
     "Executa as ROMs de máquinas mais recentes, p. ex. Stern SPIKE 2, Chicago Gaming ou Spooky Pinball. Todas as outras continuam a ser executadas pelo plugin PinMAME."),
    (P + "component_missing", "Install VPMU in the \"VPMU\" tab first", "Installieren Sie zuerst VPMU im Tab \"VPMU\"", "Instale primero VPMU en la pestaña \"VPMU\"", "Installez d'abord VPMU dans l'onglet « VPMU »", "Installa prima VPMU nella scheda \"VPMU\"", "Instale primeiro o VPMU no separador \"VPMU\""),
    (P + "uninstall_hint", "The plugin folder is deleted, including the parts VPMU has downloaded for some games. Your ROMs are kept, but tables that need the plugin can no longer be played.",
     "Der Plugin-Ordner wird gelöscht, auch die Teile, die VPMU für manche Spiele heruntergeladen hat. Ihre ROMs bleiben erhalten, aber Tische, die das Plugin benötigen, können nicht mehr gespielt werden.",
     "Se elimina la carpeta del plugin, incluidas las partes que VPMU ha descargado para algunos juegos. Sus ROMs se conservan, pero las mesas que necesitan el plugin ya no se podrán jugar.",
     "Le dossier du plugin est supprimé, y compris les éléments que VPMU a téléchargés pour certains jeux. Vos ROMs sont conservées, mais les tables qui nécessitent le plugin ne sont plus jouables.",
     "La cartella del plugin viene eliminata, comprese le parti che VPMU ha scaricato per alcuni giochi. Le ROM vengono mantenute, ma i tavoli che richiedono il plugin non sono più giocabili.",
     "A pasta do plugin é eliminada, incluindo as partes que o VPMU transferiu para alguns jogos. As suas ROMs são mantidas, mas as mesas que precisam do plugin deixam de poder ser jogadas."),
    (P + "enable_hint", "The PinMAME plugin stays enabled, both are used for different ROMs.", "Das PinMAME-Plugin bleibt aktiviert, beide werden für unterschiedliche ROMs verwendet.", "El plugin PinMAME sigue activado, ambos se usan para ROMs diferentes.", "Le plugin PinMAME reste activé, les deux servent à des ROMs différentes.", "Il plugin PinMAME resta attivo, entrambi sono usati per ROM diverse.", "O plugin PinMAME continua ativado, ambos são usados para ROMs diferentes."),
    ("dialog.vpmu_rom", "Create ROM", "ROM erstellen", "Crear ROM", "Créer la ROM", "Crea ROM", "Criar ROM"),
    (T + "create_rom", "Create ROM…", "ROM erstellen…", "Crear ROM…", "Créer la ROM…", "Crea ROM…", "Criar ROM…"),
    (T + "create_rom_tooltip", "Creates the ROM from the software of the machine (VPMU).", "Erstellt das ROM aus der Software des Flippers (VPMU).", "Crea la ROM a partir del software de la máquina (VPMU).", "Crée la ROM à partir du logiciel du flipper (VPMU).", "Crea la ROM dal software del flipper (VPMU).", "Cria a ROM a partir do software da máquina (VPMU)."),
    (T + "description", "VPMU creates the ROM from the original software of the machine, e.g. the SD card image or the update package of the manufacturer. VPin Studio and VPMU contain no ROMs, you have to provide the software yourself.",
     "VPMU erstellt das ROM aus der Originalsoftware des Flippers, z. B. dem SD-Karten-Image oder dem Update-Paket des Herstellers. VPin Studio und VPMU enthalten keine ROMs, die Software müssen Sie selbst bereitstellen.",
     "VPMU crea la ROM a partir del software original de la máquina, p. ej. la imagen de la tarjeta SD o el paquete de actualización del fabricante. VPin Studio y VPMU no contienen ROMs, debe proporcionar el software usted mismo.",
     "VPMU crée la ROM à partir du logiciel d'origine du flipper, p. ex. l'image de la carte SD ou le paquet de mise à jour du fabricant. VPin Studio et VPMU ne contiennent aucune ROM, vous devez fournir le logiciel vous-même.",
     "VPMU crea la ROM dal software originale del flipper, ad es. l'immagine della scheda SD o il pacchetto di aggiornamento del produttore. VPin Studio e VPMU non contengono ROM, il software va fornito da te.",
     "O VPMU cria a ROM a partir do software original da máquina, p. ex. a imagem do cartão SD ou o pacote de atualização do fabricante. O VPin Studio e o VPMU não contêm ROMs, tem de fornecer o software."),
    (T + "machine", "Machine:", "Flipper:", "Máquina:", "Flipper :", "Flipper:", "Máquina:"),
    (T + "played_by", "Played by:", "Gespielt von:", "Ejecutada por:", "Exécutée par :", "Eseguita da:", "Executada por:"),
    (T + "played_by_vpmu", "VPMU plugin of VPX 10.9", "VPMU-Plugin von VPX 10.9", "Plugin VPMU de VPX 10.9", "Plugin VPMU de VPX 10.9", "Plugin VPMU di VPX 10.9", "Plugin VPMU do VPX 10.9"),
    (T + "played_by_pinmame", "PinMAME", "PinMAME", "PinMAME", "PinMAME", "PinMAME", "PinMAME"),
    (T + "unknown_version", "The version \"{0}\" of this game is not in the list of known VPMU ROMs. It can only be created if your VPMU version supports it.",
     "Die Version \"{0}\" dieses Spiels ist nicht in der Liste der bekannten VPMU-ROMs. Sie kann nur erstellt werden, wenn Ihre VPMU-Version sie unterstützt.",
     "La versión \"{0}\" de este juego no está en la lista de ROMs conocidas de VPMU. Solo se puede crear si su versión de VPMU la admite.",
     "La version « {0} » de ce jeu ne figure pas dans la liste des ROMs VPMU connues. Elle ne peut être créée que si votre version de VPMU la prend en charge.",
     "La versione \"{0}\" di questo gioco non è nell''elenco delle ROM VPMU note. Può essere creata solo se la tua versione di VPMU la supporta.",
     "A versão \"{0}\" deste jogo não está na lista de ROMs conhecidas do VPMU. Só pode ser criada se a sua versão do VPMU a suportar."),
    (T + "plugin_missing", "The table needs the VPMU plugin to play this ROM, but it is not enabled for \"{0}\". Install it in \"System Manager → Updates → Visual Pinball → Plugins\".",
     "Der Tisch benötigt für dieses ROM das VPMU-Plugin, es ist für \"{0}\" aber nicht aktiviert. Installieren Sie es unter \"System Manager → Updates → Visual Pinball → Plugins\".",
     "La mesa necesita el plugin VPMU para esta ROM, pero no está activado para \"{0}\". Instálelo en \"System Manager → Actualizaciones → Visual Pinball → Plugins\".",
     "La table a besoin du plugin VPMU pour cette ROM, mais il n''est pas activé pour « {0} ». Installez-le dans « System Manager → Mises à jour → Visual Pinball → Plugins ».",
     "Il tavolo richiede il plugin VPMU per questa ROM, ma non è attivo per \"{0}\". Installalo in \"System Manager → Aggiornamenti → Visual Pinball → Plugin\".",
     "A mesa precisa do plugin VPMU para esta ROM, mas este não está ativado para \"{0}\". Instale-o em \"System Manager → Atualizações → Visual Pinball → Plugins\"."),
    (T + "software", "Software of the Machine", "Software des Flippers", "Software de la máquina", "Logiciel du flipper", "Software del flipper", "Software da máquina"),
    (T + "software_hint", "The version of the software must match the ROM of the table. Archives do not have to be extracted. If a game needs several files, e.g. an image and its update, select all of them.",
     "Die Version der Software muss zum ROM des Tisches passen. Archive müssen nicht entpackt werden. Benötigt ein Spiel mehrere Dateien, z. B. ein Image und dessen Update, wählen Sie alle aus.",
     "La versión del software debe coincidir con la ROM de la mesa. No es necesario descomprimir los archivos. Si un juego necesita varios archivos, p. ej. una imagen y su actualización, selecciónelos todos.",
     "La version du logiciel doit correspondre à la ROM de la table. Il n'est pas nécessaire d'extraire les archives. Si un jeu nécessite plusieurs fichiers, p. ex. une image et sa mise à jour, sélectionnez-les tous.",
     "La versione del software deve corrispondere alla ROM del tavolo. Non serve estrarre gli archivi. Se un gioco richiede più file, ad es. un'immagine e il suo aggiornamento, selezionali tutti.",
     "A versão do software tem de corresponder à ROM da mesa. Não é preciso extrair os arquivos. Se um jogo precisar de vários ficheiros, p. ex. uma imagem e a sua atualização, selecione todos."),
    (T + "choose_files", "Choose Files…", "Dateien auswählen…", "Elegir archivos…", "Choisir des fichiers…", "Scegli file…", "Escolher ficheiros…"),
    (T + "files_prompt", "One file per line", "Eine Datei pro Zeile", "Un archivo por línea", "Un fichier par ligne", "Un file per riga", "Um ficheiro por linha"),
    (T + "remote_hint", "The ROM is created on the cabinet: copy the files there and enter their complete paths, e.g. C:\\\\Downloads\\\\image.iso.zip",
     "Das ROM wird auf dem Cabinet erstellt: Kopieren Sie die Dateien dorthin und geben Sie die vollständigen Pfade ein, z. B. C:\\\\Downloads\\\\image.iso.zip",
     "La ROM se crea en el cabinet: copie allí los archivos e introduzca sus rutas completas, p. ej. C:\\\\Downloads\\\\image.iso.zip",
     "La ROM est créée sur le cabinet : copiez-y les fichiers et saisissez leurs chemins complets, p. ex. C:\\\\Downloads\\\\image.iso.zip",
     "La ROM viene creata sul cabinet: copia lì i file e inserisci i percorsi completi, ad es. C:\\\\Downloads\\\\image.iso.zip",
     "A ROM é criada no cabinet: copie os ficheiros para lá e introduza os caminhos completos, p. ex. C:\\\\Downloads\\\\image.iso.zip"),
    (T + "filter_software", "Software Files", "Software-Dateien", "Archivos de software", "Fichiers logiciels", "File del software", "Ficheiros de software"),
    (T + "filter_all_files", "All Files", "Alle Dateien", "Todos los archivos", "Tous les fichiers", "Tutti i file", "Todos os ficheiros"),
    (T + "key", "Key:", "Schlüssel:", "Clave:", "Clé :", "Chiave:", "Chave:"),
    (T + "key_hint", "Files of this game are encrypted. You have to get the key yourself, it is only used for this ROM and not saved by VPin Studio. Enter one key per line if several are needed.",
     "Dateien dieses Spiels sind verschlüsselt. Den Schlüssel müssen Sie selbst beschaffen, er wird nur für dieses ROM verwendet und von VPin Studio nicht gespeichert. Werden mehrere benötigt, geben Sie einen pro Zeile ein.",
     "Hay archivos de este juego que están cifrados. Debe obtener la clave usted mismo, solo se usa para esta ROM y VPin Studio no la guarda. Si se necesitan varias, introduzca una por línea.",
     "Des fichiers de ce jeu sont chiffrés. Vous devez obtenir la clé vous-même, elle ne sert que pour cette ROM et n'est pas enregistrée par VPin Studio. S'il en faut plusieurs, saisissez-en une par ligne.",
     "Alcuni file di questo gioco sono crittografati. Devi procurarti la chiave, viene usata solo per questa ROM e non è salvata da VPin Studio. Se ne servono più di una, inseriscine una per riga.",
     "Há ficheiros deste jogo que estão encriptados. Tem de obter a chave, que só é usada para esta ROM e não é guardada pelo VPin Studio. Se forem necessárias várias, introduza uma por linha."),
    (T + "download", "Allow VPMU to download missing parts", "VPMU darf fehlende Teile herunterladen", "Permitir que VPMU descargue las partes que faltan", "Autoriser VPMU à télécharger les éléments manquants", "Consenti a VPMU di scaricare le parti mancanti", "Permitir que o VPMU transfira as partes em falta"),
    (T + "download_hint", "This game needs software of third parties, e.g. Unity, Godot or Python. VPMU downloads it from the manufacturers and saves it in its plugin folder, so the VPMU plugin should be installed first. The licenses of the manufacturers apply.",
     "Dieses Spiel benötigt Software von Drittanbietern, z. B. Unity, Godot oder Python. VPMU lädt sie von den Herstellern herunter und speichert sie in seinem Plugin-Ordner, daher sollte das VPMU-Plugin zuerst installiert werden. Es gelten die Lizenzen der Hersteller.",
     "Este juego necesita software de terceros, p. ej. Unity, Godot o Python. VPMU lo descarga de los fabricantes y lo guarda en la carpeta de su plugin, por lo que conviene instalar primero el plugin VPMU. Se aplican las licencias de los fabricantes.",
     "Ce jeu nécessite des logiciels tiers, p. ex. Unity, Godot ou Python. VPMU les télécharge auprès des éditeurs et les enregistre dans le dossier de son plugin, il faut donc installer d'abord le plugin VPMU. Les licences des éditeurs s'appliquent.",
     "Questo gioco richiede software di terze parti, ad es. Unity, Godot o Python. VPMU lo scarica dai produttori e lo salva nella cartella del suo plugin, quindi conviene installare prima il plugin VPMU. Valgono le licenze dei produttori.",
     "Este jogo precisa de software de terceiros, p. ex. Unity, Godot ou Python. O VPMU transfere-o dos fabricantes e guarda-o na pasta do seu plugin, por isso o plugin VPMU deve ser instalado primeiro. Aplicam-se as licenças dos fabricantes."),
    (T + "create", "Create", "Erstellen", "Crear", "Créer", "Crea", "Criar"),
    (T + "replace_confirm", "Replace the existing ROM \"{0}\"?", "Vorhandenes ROM \"{0}\" ersetzen?", "¿Reemplazar la ROM existente \"{0}\"?", "Remplacer la ROM existante « {0} » ?", "Sostituire la ROM esistente \"{0}\"?", "Substituir a ROM existente \"{0}\"?"),
    (T + "replace_confirm_hint", "The file is only replaced if the new ROM has been created successfully.", "Die Datei wird nur ersetzt, wenn das neue ROM erfolgreich erstellt wurde.", "El archivo solo se reemplaza si la nueva ROM se ha creado correctamente.", "Le fichier n'est remplacé que si la nouvelle ROM a bien été créée.", "Il file viene sostituito solo se la nuova ROM è stata creata correttamente.", "O ficheiro só é substituído se a nova ROM for criada com sucesso."),
    (T + "replace", "Replace", "Ersetzen", "Reemplazar", "Remplacer", "Sostituisci", "Substituir"),
    (T + "install_confirm", "VPMU is needed to create the ROM \"{0}\", but it is not installed.", "Zum Erstellen des ROMs \"{0}\" wird VPMU benötigt, es ist aber nicht installiert.", "Se necesita VPMU para crear la ROM \"{0}\", pero no está instalado.", "VPMU est nécessaire pour créer la ROM « {0} », mais il n''est pas installé.", "Per creare la ROM \"{0}\" serve VPMU, ma non è installato.", "O VPMU é necessário para criar a ROM \"{0}\", mas não está instalado."),
    (T + "install_confirm_hint", "It can be installed in the \"VPMU\" tab of the System Manager.", "Es kann im Tab \"VPMU\" des System Managers installiert werden.", "Se puede instalar en la pestaña \"VPMU\" del System Manager.", "Il peut être installé dans l'onglet « VPMU » du System Manager.", "Può essere installato nella scheda \"VPMU\" del System Manager.", "Pode ser instalado no separador \"VPMU\" do System Manager."),
    (T + "open_component", "Open VPMU Tab", "Tab \"VPMU\" öffnen", "Abrir pestaña VPMU", "Ouvrir l'onglet VPMU", "Apri scheda VPMU", "Abrir separador VPMU"),
]

SERVER = [
    (S + "title", "Creating ROM \"{0}\"", "ROM \"{0}\" wird erstellt", "Creando la ROM \"{0}\"", "Création de la ROM « {0} »", "Creazione della ROM \"{0}\"", "A criar a ROM \"{0}\""),
    (S + "status.creating", "VPMU is creating {0}…", "VPMU erstellt {0}…", "VPMU está creando {0}…", "VPMU crée {0}…", "VPMU sta creando {0}…", "O VPMU está a criar {0}…"),
    (S + "status.installing", "Moving the ROM to {0}…", "ROM wird nach {0} verschoben…", "Moviendo la ROM a {0}…", "Déplacement de la ROM vers {0}…", "Spostamento della ROM in {0}…", "A mover a ROM para {0}…"),
    (S + "error.build_running", "VPMU is creating a ROM. Wait until it is finished.", "VPMU erstellt gerade ein ROM. Warten Sie, bis es fertig ist.", "VPMU está creando una ROM. Espere a que termine.", "VPMU est en train de créer une ROM. Attendez la fin.", "VPMU sta creando una ROM. Attendi che finisca.", "O VPMU está a criar uma ROM. Aguarde até terminar."),
    (S + "error.not_installed", "VPMU is not installed.", "VPMU ist nicht installiert.", "VPMU no está instalado.", "VPMU n'est pas installé.", "VPMU non è installato.", "O VPMU não está instalado."),
    (S + "error.not_supported", "VPMU can not create the ROM \"{0}\".", "VPMU kann das ROM \"{0}\" nicht erstellen.", "VPMU no puede crear la ROM \"{0}\".", "VPMU ne peut pas créer la ROM « {0} ».", "VPMU non può creare la ROM \"{0}\".", "O VPMU não consegue criar a ROM \"{0}\"."),
    (S + "error.no_files", "No software file has been selected.", "Es wurde keine Software-Datei ausgewählt.", "No se ha seleccionado ningún archivo de software.", "Aucun fichier logiciel n'a été sélectionné.", "Non è stato selezionato alcun file del software.", "Não foi selecionado nenhum ficheiro de software."),
    (S + "error.file_not_found", "The file \"{0}\" was not found on the cabinet.", "Die Datei \"{0}\" wurde auf dem Cabinet nicht gefunden.", "No se ha encontrado el archivo \"{0}\" en el cabinet.", "Le fichier « {0} » est introuvable sur le cabinet.", "Il file \"{0}\" non è stato trovato sul cabinet.", "O ficheiro \"{0}\" não foi encontrado no cabinet."),
    (S + "error.failed", "The ROM was not created: {0}", "Das ROM wurde nicht erstellt: {0}", "No se ha creado la ROM: {0}", "La ROM n''a pas été créée : {0}", "La ROM non è stata creata: {0}", "A ROM não foi criada: {0}"),
    (S + "error.no_rom", "VPMU did not create a ROM from the selected files.", "VPMU hat aus den ausgewählten Dateien kein ROM erstellt.", "VPMU no ha creado ninguna ROM con los archivos seleccionados.", "VPMU n'a créé aucune ROM à partir des fichiers sélectionnés.", "VPMU non ha creato alcuna ROM dai file selezionati.", "O VPMU não criou nenhuma ROM a partir dos ficheiros selecionados."),
    (S + "error.other_rom", "The software has another version: the ROM \"{0}\" was created, but the table needs \"{1}\".", "Die Software hat eine andere Version: Das ROM \"{0}\" wurde erstellt, der Tisch benötigt aber \"{1}\".", "El software tiene otra versión: se ha creado la ROM \"{0}\", pero la mesa necesita \"{1}\".", "Le logiciel est d''une autre version : la ROM « {0} » a été créée, mais la table a besoin de « {1} ».", "Il software ha un''altra versione: è stata creata la ROM \"{0}\", ma il tavolo richiede \"{1}\".", "O software tem outra versão: foi criada a ROM \"{0}\", mas a mesa precisa de \"{1}\"."),
]


def append(path, rows, column, escape):
    raw = open(path, "rb").read()
    nl = b"\r\n" if b"\r\n" in raw else b"\n"
    text = "".join("%s=%s\n" % (r[0], r[column]) for r in rows if ("\n%s=" % r[0]).encode() not in raw)
    if escape:
        text = "".join(c if ord(c) < 128 else "\\u%04x" % ord(c) for c in text)
    if not raw.endswith(b"\n"):
        raw += nl
    open(path, "wb").write(raw + text.encode("utf-8").replace(b"\n", nl))


if __name__ == "__main__":
    for i, lang in enumerate(["", "_de", "_es", "_fr", "_it", "_pt"]):
        append("vpin-studio-commons/src/main/resources/de/mephisto/vpin/ui/messages/messages%s.properties" % lang, UI, i + 1, False)
        append("vpin-studio-server/src/main/resources/messages/messages%s.properties" % lang, SERVER, i + 1, True)
