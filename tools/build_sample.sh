#!/usr/bin/env bash
# Rebuilds the bundled demo binary and the copy used by the JVM tests.
# Requires gcc + binutils; the committed .elf files are the build outputs.
set -euo pipefail
cd "$(dirname "$0")/sample"
gcc -O0 -fno-pic -no-pie -fno-stack-protector -nostdlib -static \
    -Wl,--build-id=none -e _start -o sample.elf sample.c
mkdir -p ../../app/src/main/assets/sample ../../app/src/test/resources
cp sample.elf ../../app/src/main/assets/sample/sample.elf
cp sample.elf ../../app/src/test/resources/sample.elf
echo "rebuilt $(wc -c < sample.elf) byte sample.elf"
