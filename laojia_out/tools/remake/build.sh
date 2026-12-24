#!/bin/bash
# usage: EP=ep1|ep2 build.sh <workdir with new.jpg, warp.png, fonts/, mix.wav, time.json> <out.mp4>
set -e; cd "$(dirname "$0")"; export PYTHONPATH=.; n=$(nproc); W=$1; pids=()
for i in $(seq 0 $((n-1))); do python3 render.py "$W" part $i $n "$W/part$i.mp4" & pids+=($!); done
for p in "${pids[@]}"; do wait $p; done
for i in $(seq 0 $((n-1))); do echo "file '$W/part$i.mp4'"; done > "$W/parts.txt"
ffmpeg -y -v error -f concat -safe 0 -i "$W/parts.txt" -i "$W/mix.wav" -af loudnorm=I=-14:TP=-1.5:LRA=11 -ar 44100 -c:v libx264 -preset faster -crf 21 -maxrate 9M -bufsize 18M -pix_fmt yuv420p -profile:v high -c:a aac -b:a 192k -shortest -movflags +faststart "$2"
