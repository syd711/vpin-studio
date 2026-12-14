#!/bin/sh
# survive the end of the app that started this script (killall below)
trap '' HUP INT TERM
sleep 4
LOG='{{MAC_WRITE_PATH}}Logs/vpin-studio-ui.log'
APP='{{MAC_APP_PATH}}'
if [ -f '{{MAC_WRITE_PATH}}/vpin-studio-ui-jar.zip' ]; then
  echo "Unzipping jar..." >> "$LOG" 2>&1
  unzip -o '{{MAC_WRITE_PATH}}/vpin-studio-ui-jar.zip' -d '{{MAC_WRITE_PATH}}_updatefolder' >> "$LOG" 2>&1
  echo "Removing Zip..." >> "$LOG" 2>&1
  rm -f '{{MAC_WRITE_PATH}}vpin-studio-ui-jar.zip' >> "$LOG" 2>&1
fi
echo "Closing App..." >> "$LOG" 2>&1
killall VPin-Studio >> "$LOG" 2>&1
sleep 2

# Java runtime swap, only if RuntimeUpdater staged a validated runtime in runtime.new.
NEW='{{MAC_WRITE_PATH}}runtime.new'
OLD='{{MAC_WRITE_PATH}}runtime.old'
RT="$APP/Contents/runtime"
if [ -x "$NEW/Contents/Home/bin/java" ]; then
  echo "Swapping Java runtime..." >> "$LOG" 2>&1
  rm -rf "$OLD"
  if mv "$RT" "$OLD" >> "$LOG" 2>&1; then
    if mv "$NEW" "$RT" >> "$LOG" 2>&1 && "$RT/Contents/Home/bin/java" -version >> "$LOG" 2>&1; then
      echo "Java runtime updated, the previous one is deleted on the next start." >> "$LOG" 2>&1
    else
      echo "ERROR: The new runtime does not start, restoring the previous one." >> "$LOG" 2>&1
      rm -rf "$RT"
      mv "$OLD" "$RT" >> "$LOG" 2>&1
    fi
  else
    echo "ERROR: The app bundle is not writable, download the new DMG instead." >> "$LOG" 2>&1
  fi
fi

if [ -f '{{MAC_WRITE_PATH}}_updatefolder/vpin-studio-ui.jar' ]; then
  echo "Moving Jar..." >> "$LOG" 2>&1
  cp -vf '{{MAC_WRITE_PATH}}_updatefolder/vpin-studio-ui.jar' '{{MAC_JAR_PATH}}' >> "$LOG" 2>&1

  # only after the jar is in place
  echo "Updating Version..." >> "$LOG" 2>&1
  sed -i '' 's/{{OLD_VERSION_RE}}/{{NEW_VERSION}}/g' "$APP/Contents/Info.plist" "$APP/Contents/app/VPin-Studio.cfg" >> "$LOG" 2>&1

  echo "Removing _updatefolder..." >> "$LOG" 2>&1
  rm -rf '{{MAC_WRITE_PATH}}_updatefolder' >> "$LOG" 2>&1
fi


# the bundle content changed: ad-hoc re-sign like the CI build does
echo "Re-signing app..." >> "$LOG" 2>&1
codesign --force --deep --sign - "$APP" >> "$LOG" 2>&1
xattr -cr "$APP" >> "$LOG" 2>&1

echo "Restarting client..." >> "$LOG" 2>&1
open -n "$APP" >> "$LOG" 2>&1