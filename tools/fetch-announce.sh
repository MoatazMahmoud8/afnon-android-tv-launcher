#!/usr/bin/env bash
# Records the 12 spoken lines in tools/announce-lines.txt (the reminder before each prayer and "its time has begun")
# into app/src/main/assets/announce/<name>.mp3 for Announce.java, with a Microsoft neural Arabic voice through
# edge-tts (pip install edge-tts; it needs the internet while it runs, the app never does). They are not committed
# (.gitignore): the voice is for your own use, not ours to redistribute. Without them the reminders still show,
# silently.
#   bash tools/fetch-announce.sh              # only the missing clips
#   FORCE=1 bash tools/fetch-announce.sh      # all of them again (after changing the voice or a line)
#   VOICE=ar-EG-ShakirNeural bash tools/fetch-announce.sh   # another voice: python -m edge_tts --list-voices | grep ^ar-
#
# Every line is retried until it holds real audio: edge-tts throttles a run of quick requests, and a build once
# shipped with five good before_* clips, an empty before_isha.mp3 and no now_* clips at all, because the first
# failure ended the run. A clip counts only above MIN_BYTES; anything smaller (or missing) is recorded again,
# and a line that keeps failing is named at the end instead of quietly skipped.
set -e
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
DEST="$ROOT/app/src/main/assets/announce"
VOICE="${VOICE:-ar-SA-HamedNeural}"
MIN_BYTES=4096

PY=""
for p in python3 python; do
  if command -v "$p" >/dev/null 2>&1 && "$p" -c 'import edge_tts' 2>/dev/null; then PY="$p"; break; fi
done
if [ -z "$PY" ]; then
  echo "fetch-announce: edge-tts not found (pip install edge-tts); the spoken reminders stay silent." >&2
  exit 1
fi

recorded() { [ -s "$1" ] && [ "$(wc -c < "$1")" -gt "$MIN_BYTES" ]; }

mkdir -p "$DEST"
echo "voice: $VOICE"
missing=""
while IFS='|' read -r name text || [ -n "$name" ]; do
  name="${name%$'\r'}"; text="${text%$'\r'}"
  [ -n "$name" ] || continue
  out="$DEST/$name.mp3"
  if [ -z "$FORCE" ] && recorded "$out"; then continue; fi
  ok=""
  for attempt in 1 2 3 4; do
    rm -f "$out"
    if "$PY" -m edge_tts --voice "$VOICE" --text "$text" --write-media "$out" 2>/dev/null && recorded "$out"; then
      ok=1
      break
    fi
    sleep $((attempt * 4))
  done
  if [ -n "$ok" ]; then
    echo "  $name.mp3 ($(( $(wc -c < "$out") / 1024 )) KB)"
  else
    echo "  $name.mp3: not recorded (edge-tts kept failing); that line stays silent" >&2
    missing="$missing $name"
  fi
  sleep 1
done < "$ROOT/tools/announce-lines.txt"
if [ -n "$missing" ]; then
  echo "fetch-announce: missing clips:$missing" >&2
  exit 1
fi
echo "Spoken lines are in $DEST"
