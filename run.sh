#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")"
if [ "$(uname -s)" = Linux ] && [ -f dist/focusforge.jar ]; then
  java --module-path dist/linux/lib --add-modules javafx.controls -cp 'dist/focusforge.jar:dist/linux/lib/*' com.focusforge.Launcher
else
  mvn javafx:run
fi
