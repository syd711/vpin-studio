- run a deep analysis of the overlay integration, not the layout, only the functionality
- run a deep analysis of the remote file editing and the embedded editor, the layout and the functionality
- move all log files to the subfolder logs, including the ui and the server. make sure the log bundling for error reports is still working and that when running as installed version the logs also end up in a subfolder
- redesign all upload dialogs according to the styleguide. skip the table upload dialog and the .dif dialog since these are already covered.
- for the server and ui maven modules, check if the files located in the root folder of the modules (next to the pom.xml) are actually required. Also check if I accidentally deleted files which are still required. if they are required, think about a better location for these files.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\backglassmanager\dialogs according to the styleguide. skip the res-generator which has already been changed.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\backups\dialogs according to the styleguide.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\components\dialogs according to the styleguide.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\mania\dialogs according to the styleguide.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\vpxz\dialogs according to the styleguide.
- redesign the dialogs in C:\workspace\vpin-studio\vpin-studio-ui\src\main\resources\de\mephisto\vpin\ui\tables\dialogs according to the styleguide. note them some of these dialogs have already been restyled and can be skipped.
- check all instances of de.mephisto.vpin.ui.util.ProgressModel. Check where the process is indetermine and adding a real progress makes sense and is possible.
- make a deep review of the wiki documentation. make sure that no documentation is in the "documentation" folder of the Studio except screenshots. Rewrite articles if required. create new documenatation where it is feasable. Make sure the documenation feature of the mcp server has everything it needs. consider also the .md files you generated in the .claude fodler for the different analysis and their fixes. 

## Designer: open questions (from the functional analysis, 2026-11-29)

- Import of a template file: the imported template now always becomes a template of the tab the import was started
  from (a highscore template imported on the Wheels tab becomes a wheel template). Alternative: keep the type of the
  file and switch to its tab, or reject a type mismatch. Which behavior is wanted?
- Deleting a template: its tables fall back to the Default template, the table designs based on it are kept, their
  values are frozen and they are based on the Default template from now on (so the locked layers of the Default
  template apply to them). Should these designs rather be deleted too, or should the delete be refused while the
  template is in use?
- "Apply font to all templates" also changes the table designs (custom cards) of the tab, not only the templates.
  Intended?
- Card generation on table exit was removed: the highscore scan on exit generates the card when the scores changed.
  Changes of the Mania friends scores alone therefore no longer regenerate the card on table exit. OK?
- Wheel templates: a generated wheel is never used as the wheel icon input of a wheel template anymore (it would stack
  up with every generation); the original wheel is used when it was backed up ("backup asset" setting), otherwise the
  wheel icon layer stays empty after the first generation. Should wheel generation always keep the original wheel?
- `CardTemplatesService.checkVersion()` has no migrations yet; templates with a newer version are used as they are.
  Should templates of newer Studio versions be rejected on import?
