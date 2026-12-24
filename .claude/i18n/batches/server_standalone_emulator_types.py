# Standalone mode: setup of all emulator types, PUP packs of Future Pinball
TITLE = "standalone emulator types"
BASE = "vpin-studio-server/src/main/java/de/mephisto/vpin/server"
BUNDLE = "vpin-studio-server/src/main/resources/messages"
IMPORT = "import de.mephisto.vpin.server.util.ServerMessages;"
CALL = "ServerMessages."
ESCAPE_UNICODE = True

NEW_KEYS = [
    ("emulator.setup.windows_only_title", "This emulator type is not supported on this system.", "Dieser Emulatortyp wird auf diesem System nicht unterstützt.", "Este tipo de emulador no es compatible con este sistema.", "Ce type d'émulateur n'est pas pris en charge sur ce système.", "Questo tipo di emulatore non è supportato su questo sistema.", "Este tipo de emulador não é suportado neste sistema."),
    ("emulator.setup.windows_only_text", '"{0}" is only available on Windows.', '"{0}" ist nur unter Windows verfügbar.', '"{0}" solo está disponible en Windows.', '"{0}" est uniquement disponible sous Windows.', '"{0}" è disponibile solo su Windows.', '"{0}" só está disponível no Windows.'),
    ("emulator.setup.folder_not_found_title", "Installation folder not found.", "Installationsordner nicht gefunden.", "No se encontró la carpeta de instalación.", "Dossier d'installation introuvable.", "Cartella di installazione non trovata.", "Pasta de instalação não encontrada."),
    ("emulator.setup.folder_not_found_text", 'The folder "{0}" does not exist on the server.', 'Der Ordner "{0}" existiert auf dem Server nicht.', 'La carpeta "{0}" no existe en el servidor.', 'Le dossier "{0}" n\'\'existe pas sur le serveur.', 'La cartella "{0}" non esiste sul server.', 'A pasta "{0}" não existe no servidor.'),
    ("puppack.error.no_player", "The PUP packs of this emulator are played by the PinUP Player, but no PinUP Player installation was found.", "Die PUP-Packs dieses Emulators werden vom PinUP Player abgespielt, es wurde aber keine PinUP Player-Installation gefunden.", "Los PUP Packs de este emulador se reproducen con PinUP Player, pero no se encontró ninguna instalación de PinUP Player.", "Les PUP Packs de cet émulateur sont lus par PinUP Player, mais aucune installation de PinUP Player n'a été trouvée.", "I PUP Pack di questo emulatore vengono riprodotti da PinUP Player, ma non è stata trovata alcuna installazione di PinUP Player.", "Os PUP Packs deste emulador são reproduzidos pelo PinUP Player, mas não foi encontrada nenhuma instalação do PinUP Player."),
]
