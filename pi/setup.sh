#!/usr/bin/env bash
# Ceiling Sky receiver setup for a Raspberry Pi (Zero 2 W or newer) with an RTL-SDR stick.
# Installs readsb + tar1090 (wiedehopf's installer), sets the location, and serves Ceiling Sky
# at http://<pi>/ reading this Pi's own receiver.
#
# On the Pi:
#   curl -fsSL https://raw.githubusercontent.com/LeoRWharfe/leostar/main/pi/setup.sh -o setup.sh
#   sudo bash setup.sh "YOUR POSTCODE"
# Safe to run again (e.g. with a new postcode at a new house).
#
# Quick update (a minute, no reinstall): new Ceiling Sky page and/or a new postcode
#   sudo bash setup.sh --update              keeps the current location
#   sudo bash setup.sh --update "POSTCODE"   moves it
set -euo pipefail

UPDATE=0
if [ "${1:-}" = "--update" ]; then UPDATE=1; shift; fi
POSTCODE="${1:-}"
REPO_RAW="https://raw.githubusercontent.com/LeoRWharfe/leostar/main"
DOCROOT=/var/www/html

step() { echo; echo "==> $*"; }
die()  { echo; echo "!! $*"; exit 1; }

[ "$(uname -s)" = "Linux" ] && grep -qi "raspberry pi" /proc/device-tree/model 2>/dev/null \
  || die "This isn't the Raspberry Pi. Log in to the Pi first (ssh or Raspberry Pi Connect), then run this there."
[ "$(id -u)" -eq 0 ] || die "Run it with sudo:  sudo bash setup.sh \"YOUR POSTCODE\""
case "$POSTCODE" in *"YOUR"*|*"POSTCODE"*) die "Replace YOUR POSTCODE with your real postcode, e.g.  sudo bash setup.sh \"CH1 4BJ\"";; esac
command -v lsusb >/dev/null || { apt-get update -qq; DEBIAN_FRONTEND=noninteractive apt-get install -y -qq usbutils >/dev/null; }

if [ "$UPDATE" = 0 ]; then
step "1/6 Looking for the radio stick"
if lsusb | grep -qiE '0bda:(2832|2838)'; then
  echo "Found an RTL2832U radio stick."
else
  lsusb || true
  die "No RTL-SDR stick found. Check it is in the OTG adapter, and the adapter is in the Pi's port marked USB (not PWR)."
fi

step "2/6 Installing basics (a few minutes)"
apt-get update -qq
DEBIAN_FRONTEND=noninteractive apt-get install -y -qq curl wget jq >/dev/null

step "3/6 Installing readsb + tar1090 (it compiles on the Pi: allow 15-30 minutes on a Zero 2 W, don't unplug it)"
wget -qO /tmp/readsb-install.sh https://github.com/wiedehopf/adsb-scripts/raw/master/readsb-install.sh
bash /tmp/readsb-install.sh </dev/null
else
  command -v readsb-set-location >/dev/null || die "readsb isn't installed yet. Run the full setup first:  sudo bash setup.sh \"POSTCODE\""
  echo "Quick update: skipping the stick check and the readsb install."
fi

step "4/6 Setting the location"
LAT=""; LON=""
if [ -n "$POSTCODE" ]; then
  PC=$(echo "$POSTCODE" | tr -d ' ')
  J=$(curl -fsS "https://api.postcodes.io/postcodes/$PC" || curl -fsS "https://api.postcodes.io/outcodes/$PC" || true)
  LAT=$(echo "$J" | jq -r '.result.latitude // empty' 2>/dev/null || true)
  LON=$(echo "$J" | jq -r '.result.longitude // empty' 2>/dev/null || true)
fi
if [ -n "$LAT" ] && [ -n "$LON" ]; then
  readsb-set-location "$LAT" "$LON"
  echo "Location set to $POSTCODE ($LAT, $LON)."
elif [ "$UPDATE" = 1 ] && [ -z "$POSTCODE" ]; then
  # keep the location readsb already has
  LAT=$(grep -oE -- '--lat[ =]-?[0-9.]+' /etc/default/readsb 2>/dev/null | grep -oE -- '-?[0-9.]+$' | head -1 || true)
  LON=$(grep -oE -- '--lon[ =]-?[0-9.]+' /etc/default/readsb 2>/dev/null | grep -oE -- '-?[0-9.]+$' | head -1 || true)
  if [ -n "$LAT" ]; then echo "Keeping the current location ($LAT, $LON)."; else echo "No location set yet. Add a postcode:  sudo bash setup.sh --update \"POSTCODE\""; fi
else
  echo "No postcode given (or not recognised): skipping. Run again with:  sudo bash setup.sh \"POSTCODE\""
fi

step "5/6 Installing Ceiling Sky"
mkdir -p "$DOCROOT"
curl -fsSL "$REPO_RAW/public/flights/index.html" -o /tmp/ceiling-sky.html
CFG="<script>window.CEILING_SKY_LOCAL='/tar1090/data/aircraft.json';"
if [ -n "$LAT" ]; then CFG="$CFG window.CEILING_SKY_HOME=[$LAT,$LON];"; fi
CFG="$CFG</script>"
awk -v cfg="$CFG" '{print} /<head>/ && !done {print cfg; done=1}' /tmp/ceiling-sky.html > "$DOCROOT/index.html"
chmod 644 "$DOCROOT/index.html"

# Pi Zero Wi-Fi power saving drops connections: turn it off.
if [ -d /etc/NetworkManager/conf.d ]; then
  printf '[connection]\nwifi.powersave = 2\n' > /etc/NetworkManager/conf.d/99-no-powersave.conf
fi
systemctl restart lighttpd || true

[ "$UPDATE" = 1 ] && { echo; echo "Updated. Reload the page on the projector (or just wait: it picks it up next time it opens)."; exit 0; }

step "6/6 Checking the receiver"
sleep 5
journalctl -u readsb --no-pager -n 40 | grep -iE 'tuner|found|rafael|fitipower|elonics|error' || true
if journalctl -u readsb --no-pager -n 200 | grep -qiE 'FC0012|FC0013|E4000'; then
  echo "!! This stick's tuner may not reach 1090 MHz properly. Expect few or no planes; it may need returning."
fi

IP=$(hostname -I | awk '{print $1}')
echo
echo "All done."
echo "  Ceiling Sky:        http://$IP/       (or http://$(hostname).local/ on a Mac)"
echo "  Receiver map:       http://$IP/tar1090/"
echo "  Planes may take a minute to appear. Put the antenna by a window."
