#!/bin/sh
# Rebuild the bundled library: build.sh [gl.xml]. With gl.xml the forwarding table is generated again.
# gl.xml is the Khronos registry: https://github.com/KhronosGroup/OpenGL-Registry/blob/main/xml/gl.xml
set -e
cd "$(dirname "$0")"
[ -z "$1" ] || python3 generate.py names.txt "$1" .
clang -O2 -Wall -Wno-unused-function -arch arm64 -mmacosx-version-min=11.0 -dynamiclib -install_name @rpath/libauramgl.dylib \
    -o ../../resources/natives/macos-arm64/libauramgl.dylib commandthread.c entry.s stubs.s -framework OpenGL -lobjc
