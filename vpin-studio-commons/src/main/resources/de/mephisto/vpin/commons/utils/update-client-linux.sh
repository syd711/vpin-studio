#!/bin/bash
sleep 4
cd "$(dirname "$0")"
mkdir -p logs
LOG=logs/vpin-studio-ui.log

# Java runtime swap, only if RuntimeUpdater staged a validated runtime in jre.new.
if [ -x jre.new/bin/java ]; then
  legacy=""
  if [ ! -d jre ]; then
    for d in zulu*-linux_x64; do
      if [ -d "$d" ] && [ ! -L "$d" ]; then legacy="$d"; fi
    done
  fi
  rm -rf jre.old
  if [ -n "$legacy" ]; then
    mv "$legacy" jre.old
  elif [ -d jre ]; then
    mv jre jre.old
  fi
  mv jre.new jre
  rm -f jre/.required
  if ./jre/bin/java -version > /dev/null 2>&1; then
    # launchers of older releases still start ./zulu*-linux_x64/bin/java
    if [ -n "$legacy" ]; then ln -s jre "$legacy"; fi
    echo "$(date) INFO: Java runtime updated, the previous one is deleted on the next start." >> "$LOG"
  else
    echo "$(date) ERROR: The new runtime does not start, restoring the previous one." >> "$LOG"
    rm -rf jre
    if [ -n "$legacy" ]; then mv jre.old "$legacy"; elif [ -d jre.old ]; then mv jre.old jre; fi
  fi
fi

# App update, skipped for a runtime-only update.
if [ -f vpin-studio-ui-jar.zip ]; then
  unzip -o vpin-studio-ui-jar.zip
  rm vpin-studio-ui-jar.zip
fi
./VPin-Studio-linux_x64.sh &
