# rom2altsound component of the System Manager.
from vpmu import append

UI = [
    ("components.components.rom2altsound",) + ("rom2altsound",) * 6,
    ("components.rom2altsound.open_folder", "Open rom2altsound installation folder", "rom2altsound-Installationsordner öffnen", "Abrir la carpeta de instalación de rom2altsound", "Ouvrir le dossier d'installation de rom2altsound", "Apri la cartella di installazione di rom2altsound", "Abrir a pasta de instalação do rom2altsound"),
    ("components.rom2altsound.hint", "rom2altsound creates ALT sound packs from ROMs. Once it is installed, the ALT Sound section of a table has a button for it.",
     "rom2altsound erstellt ALT-Sound-Pakete aus ROMs. Nach der Installation gibt es dafür einen Button im Abschnitt ALT Sound eines Tisches.",
     "rom2altsound crea paquetes ALT sound a partir de ROMs. Una vez instalado, la sección ALT Sound de una mesa tiene un botón para ello.",
     "rom2altsound crée des packs ALT sound à partir de ROMs. Une fois installé, la section ALT Sound d'une table propose un bouton pour cela.",
     "rom2altsound crea pacchetti ALT sound dalle ROM. Una volta installato, la sezione ALT Sound di un tavolo ha un pulsante per farlo.",
     "O rom2altsound cria pacotes ALT sound a partir de ROMs. Depois de instalado, a secção ALT Sound de uma mesa tem um botão para isso."),
]

SERVER = [
    ("rom2altsound.error.running", "rom2altsound is creating an ALT sound. Wait until it is finished.", "rom2altsound erstellt gerade einen ALT Sound. Warten Sie, bis er fertig ist.", "rom2altsound está creando un ALT Sound. Espere a que termine.", "rom2altsound est en train de créer un ALT Sound. Attendez la fin.", "rom2altsound sta creando un ALT Sound. Attendi che finisca.", "O rom2altsound está a criar um ALT Sound. Aguarde até terminar."),
]

if __name__ == "__main__":
    for i, lang in enumerate(["", "_de", "_es", "_fr", "_it", "_pt"]):
        append("vpin-studio-commons/src/main/resources/de/mephisto/vpin/ui/messages/messages%s.properties" % lang, UI, i + 1, False)
        append("vpin-studio-server/src/main/resources/messages/messages%s.properties" % lang, SERVER, i + 1, True)
