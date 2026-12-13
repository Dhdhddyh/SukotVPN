# Sukot VPN 3.0.0 — «تاج آبی»

## The rebrand

The same battle-tested MiliConfig engine, reborn as **Sukot** — with the crowned
Sukot king (the artwork you chose) on the launcher, the splash, the status bar, the
Windows executable and the Linux menu, and a new deep-blue identity everywhere.

- **New default theme — Sukot Blue:** the electric blue of the king's rings
  (#3D8BFF) with a cyan glow (#7DD3FC) on a deep navy field. Twelve more palettes
  remain available in Settings → Appearance.
- **Animated emblem & power button:** the crowned king now lives in the app bar
  inside a slowly rotating conic sheen, and the connect button breathes with halo
  waves while the tunnel is up and spins a blue sheen while it is starting.
- **Every MiliConfig label is gone:** the app, the quick-settings tile, the
  notifications, the Windows installer, the Linux package and the desktop window
  are all Sukot now. The package id is `com.sukot.vpn` — a fresh install, so
  uninstall the old app first if you had it.

## In-app auto-update: removed

The app no longer checks GitHub, shows update banners, or downloads and installs
APKs by itself — the `REQUEST_INSTALL_PACKAGES` permission is gone too.
**Updates now come from [@Sukotpro_Bot](https://t.me/Sukotpro_Bot) on Telegram.**

## Creators' channels

Find every announcement and the latest releases through the creators' channels:

- [@alibodama](https://t.me/alibodama)
- [@SUKOT1344](https://t.me/SUKOT1344)

## Much bigger clean-IP pool

The bundled Sukot Hub clean-IP pool grew from 696 to **2223 IPs across 33
countries**. The new entries are sampled evenly across Cloudflare's officially
published IPv4 ranges, so they are genuine anycast edge IPs ready to front your
worker; region labels follow the clean-IP community convention (typical routing
from Iran) — still verify favourites with the built-in ping test, as always.

## Protocols

VLESS over WebSocket, VLESS XHTTP, **Trojan over WebSocket** and Shadowsocks over
WebSocket run on the same bundled Xray core as before (logic untouched) — with
WARP, MASQUE, Serverless, Psiphon and Tor one tap away.

## Downloads

| Device | File |
| --- | --- |
| Weak/older phones (Android 7+, 32-bit) | `sukot-3.0.0-armeabi-v7a.apk` |
| Modern phones (Xiaomi, Samsung, …) | `sukot-3.0.0-arm64-v8a.apk` |
| Emulators / x86 devices | `sukot-3.0.0-x86_64.apk` |
| Any Android device | `sukot-3.0.0-universal.apk` |
| Windows PC | `sukot-3.0.0-windows-x64-setup.exe` |
| Linux PC | `sukot-3.0.0-linux-x64.tar.gz` |

`SHA256SUMS` and `SIGNING_CERT.txt` are attached to every release.
