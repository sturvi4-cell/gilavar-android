#!/bin/sh
# Собирает материалы для телефона: tools/materials.sh папка_mat папка_куда [mobile|desktop]
set -e
for m in "$1"/*.mat; do
  "${MATC:-matc}" -a opengl -p "${3:-mobile}" -V skinning,fog,stereo,vsm -o "$2/$(basename "$m" .mat).filamat" "$m"
done
