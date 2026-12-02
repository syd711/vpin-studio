#!/bin/sh
# Starts the VPin Studio server on Linux, see LINUX-SERVER.md
cd "$(dirname "$(readlink -f -- "$0")")"

# The bundled Java runtime lives in jre/ (see runtime.json), updates swap jre.new -> jre.
if [ ! -d jre ];
then
	for d in zulu*-linux_x64; do
		# installations before 5.8 unpacked the runtime into zulu*-linux_x64/
		if [ -d "$d" ] && [ ! -L "$d" ]; then mv "$d" jre; fi
	done
fi
if [ ! -d jre ];
then
	for archive in zulu*-linux_x64.tar.gz; do
		[ -f "$archive" ] || continue
		mkdir -p jre && tar -xzf "$archive" -C jre --strip-components=1
		break
	done
fi

# The overlay and pause menu need a display. Without one, start with -Djava.awt.headless=true.
export DISPLAY="${DISPLAY:-:0}"

exec ./jre/bin/java \
  --add-exports=javafx.graphics/com.sun.javafx.iio=ALL-UNNAMED \
  --add-exports=javafx.graphics/com.sun.javafx.iio.common=ALL-UNNAMED \
  --enable-native-access=javafx.graphics \
  --enable-native-access=javafx.media \
  --enable-native-access=ALL-UNNAMED \
  -Dfile.encoding=UTF-8 \
  "$@" \
  -jar vpin-studio-server.jar
