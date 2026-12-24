# enable / disable plugins in the Plugins tab of the Visual Pinball component (VPX 10.9)
K = "components.vpx.plugins."

NEW_KEYS = [
    (K + "enable_tooltip", "Defines if VPX loads the plugin. The value is written into VPinballX.ini, VPX must not be running.", "Legt fest, ob VPX das Plugin lädt. Der Wert wird in VPinballX.ini geschrieben, VPX darf dabei nicht laufen.", "Define si VPX carga el plugin. El valor se escribe en VPinballX.ini; VPX no debe estar en ejecución.", "Définit si VPX charge le plugin. La valeur est écrite dans VPinballX.ini, VPX ne doit pas être en cours d'exécution.", "Definisce se VPX carica il plugin. Il valore viene scritto in VPinballX.ini, VPX non deve essere in esecuzione.", "Define se o VPX carrega o plugin. O valor é escrito em VPinballX.ini; o VPX não pode estar em execução."),
    (K + "update_failed", "The plugin \"{0}\" could not be changed.", "Das Plugin \"{0}\" konnte nicht geändert werden.", "No se pudo cambiar el plugin \"{0}\".", "Le plugin \"{0}\" n''a pas pu être modifié.", "Impossibile modificare il plugin \"{0}\".", "Não foi possível alterar o plugin \"{0}\"."),
]
