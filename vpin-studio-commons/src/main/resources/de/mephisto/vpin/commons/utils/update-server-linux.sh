#!/bin/bash
sleep 8
cd "$(dirname "$0")"
mkdir -p logs
LOG=logs/vpin-studio-server.log

retries=0
while pgrep -f "vpin-studio-server.jar" > /dev/null 2>&1; do
  retries=$((retries + 1))
  if [ "$retries" -ge 15 ]; then
    echo "$(date) ERROR: Failed to stop the running server after 15 retries" >> "$LOG"
    exit 1
  fi
  sleep 2
done

sleep 5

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
if [ -f VPin-Studio-Server.zip ]; then
  # keep the configuration of the server, incl. the emulators: the archive contains the template
  keep=()
  if [ -f resources/system-linux.properties ]; then
    keep=(-x resources/system-linux.properties)
  fi
  retries=0
  until unzip -o VPin-Studio-Server.zip "${keep[@]}"; do
    retries=$((retries + 1))
    if [ "$retries" -ge 3 ]; then
      echo "$(date) ERROR: Extraction failed after $retries attempts - the downloaded archive is corrupt, not locked, so retrying extraction cannot fix it." >> "$LOG"
      rm -f VPin-Studio-Server.zip
      echo
      echo "Update failed: the downloaded update archive is corrupt."
      echo "The corrupt file has been deleted - please retry the update from VPin Studio so it can be re-downloaded."
      exit 1
    fi
    sleep 3
  done

  sleep 4
  rm -f VPin-Studio-Server.zip
fi

# Restart with the bundled runtime, the launcher passes the required JVM options.
if [ -x ./VPin-Studio-Server-linux_x64.sh ]; then
  nohup ./VPin-Studio-Server-linux_x64.sh >> "$LOG" 2>&1 &
else
  nohup java -jar vpin-studio-server.jar >> "$LOG" 2>&1 &
fi
disown
exit 0
