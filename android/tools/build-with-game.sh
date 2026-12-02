#!/usr/bin/env bash
# A stúdió fordítása a beépített játékkal (CI). A játék számainak élővé tétele (gamegen) után a Kotlin fordító egy-egy helyen
# nem fogadhatja el a cserét (pl. Long paraméter); ilyenkor a hibás számokat kizárja (gamegen/exclude.txt), és újrafordít.
# Használat: tools/build-with-game.sh <fordító task> <további gradle taskok…>   (az android/ mappából)
set -uo pipefail
compile_task="$1"; shift
for attempt in 1 2 3 4 5 6; do
  gradle --no-daemon "$compile_task" > "$RUNNER_TEMP/compile.log" 2>&1
  rc=$?
  cat "$RUNNER_TEMP/compile.log"
  if [ "$rc" -eq 0 ]; then break; fi
  echo "::group::Fordítási hiba a beépített játékban – kizárandó számok ($attempt. kör)"
  if ! python3 tools/gamegen-exclude.py "$RUNNER_TEMP/compile.log" app/build/generated/game gamegen/exclude.txt; then
    echo "::endgroup::"
    echo "::error::A fordítási hiba nem a játék számainak cseréjéből jön (lásd fent)."
    exit 1
  fi
  echo "::endgroup::"
  if [ "$attempt" -eq 6 ]; then echo "::error::Hat kör után is fordítási hiba."; exit 1; fi
done
if [ -s gamegen/exclude.txt ]; then
  echo "::notice::A forrásban maradt (nem élő) számok: $(grep -vc '^#' gamegen/exclude.txt). A lista: gamegen/exclude.txt (a futás naplójában)."
  cat gamegen/exclude.txt
fi
if [ "$#" -gt 0 ]; then gradle --no-daemon "$@"; fi
