<p align="center">
  <a href="https://github.com/Dhdhddyh/SukotVPN/stargazers"><img src="https://img.shields.io/badge/%E2%98%85_STAR-3D8BFF?style=for-the-badge&labelColor=0a1020&logo=github&logoColor=white" alt="Star this repository" /></a>
  <a href="https://github.com/Dhdhddyh/SukotVPN/fork"><img src="https://img.shields.io/badge/FORK-3D8BFF?style=for-the-badge&labelColor=0a1020&logo=github&logoColor=white" alt="Fork" /></a>
  <a href="https://github.com/Dhdhddyh/SukotVPN/issues"><img src="https://img.shields.io/badge/ISSUES-3D8BFF?style=for-the-badge&labelColor=0a1020" alt="Issues" /></a>
  <a href="https://github.com/Dhdhddyh/SukotVPN/releases"><img src="https://img.shields.io/badge/RELEASES-3D8BFF?style=for-the-badge&labelColor=0a1020&logo=rocket&logoColor=white" alt="Releases" /></a>
</p>

# Sukot VPN (Android · Windows · Linux — Flutter + Go)

**One vibrant app. Multiple ways to stay connected — Sukot & Xray-core.**

Sukot VPN brings customizable Cloudflare Workers & Pages deployment, **VLESS**, **WARP**, **MASQUE**, **Serverless**, **Psiphon**, **Tor**, a **REAL** Cloudflare/WARP/MASQUE scanner, and **Sukot Hub** (a bundled clean IP pool with country filters, 1-tap Fragment & WARP OBF presets, and live Sukot Panel sync) together in a modern Material You Expressive client — wrapped in the deep-blue Sukot theme with the crowned Sukot king on every icon.

- **Creators' channels (Telegram):** [@alibodama](https://t.me/alibodama) · [@SUKOT1344](https://t.me/SUKOT1344)
- **Updates:** the app checks nothing on its own — every new release is published by [@Sukotpro_Bot](https://t.me/Sukotpro_Bot) on Telegram.

## Which file do I install?

| Device | Asset |
| --- | --- |
| Weak/older Android phones (Android 7+, 32-bit) | `sukot-<version>-armeabi-v7a.apk` |
| Modern Android phones (Xiaomi, Samsung, Pixel, …) | `sukot-<version>-arm64-v8a.apk` |
| Android emulators / x86 tablets | `sukot-<version>-x86_64.apk` |
| Any Android device, one file, bigger download | `sukot-<version>-universal.apk` |
| Windows PC (installer with Start Menu entry and uninstaller) | `sukot-<version>-windows-x64-setup.exe` |
| Linux PC | `sukot-<version>-linux-x64.tar.gz` — unpack and run `./sukot` |

All of them are attached to every [release](https://github.com/Dhdhddyh/SukotVPN/releases).

## Key Capabilities

- **One-Tap Cloudflare Deployment:** Guided Setup Wizard deploys private Workers & Pages directly from the app using your own Cloudflare account (with Domain Fronting, ECH, and Tor fallback).
- **Multi-Protocol Core:** Native Go Xray-core (`xray/`), Psiphon (`psiphon/`), Tor + lyrebird, WARP, MASQUE and Serverless, each with live status and node selection. VLESS over WebSocket/XHTTP, Trojan over WebSocket and Shadowsocks over WebSocket all run on the same bundled core.
- **Bento Dashboard & Settings:** three focused tabs (Dashboard, Scanner, Settings), a modular 1x1/2x1/2x2 dashboard with drag-and-resize editing, expandable tools for speed, core, IP/DNS and configurable quick settings, plus a unified expressive settings centre.
- **Built-in REAL Scanner (`scanner/`):** Scan live Cloudflare IPs and WARP/MASQUE endpoints tuned to your ISP.
- **Sukot Hub Built-In:**
  - **Bundled Clean IP Pool:** 2200+ clean IPs across 33 countries — browse by country, lock a **Fixed IP**, or apply a random batch to the VLESS clean IPs in 1 tap.
  - **Sukot Presets:** 1-tap TCP Fragment presets (`Sukot Balanced`, `Sukot Aggressive DPI Bypass`, `Sukot Stealth`, `Sukot High-Speed`), WARP OBF profiles (`OBF LITE`, `OBF BALANCED`, `OBF AGGRESSIVE`, `OBF STEALTH`), and DNS/Anti-Sanction presets.
  - **Sukot Panel Sync:** Pull live `/ips` from any deployed Sukot Panel or import user subscriptions directly into Chain Proxies.
- **Dynamic Material You UI:** the deep-blue **Sukot Blue** palette ships as the default (plus 12 more), with animated halo effects on the connect button and the crowned Sukot king as the in-app emblem.
- **Everyday Power Tools:** Per-app proxy, Chain Proxies (VLESS/VMess/Trojan/Shadowsocks/WireGuard/Hysteria), Routing rules, DNS/FakeDNS, LAN sharing, Live Logs, and Config import/export.

## Windows & Linux builds

Every release also carries desktop builds of the same client. The desktop builds carry their own tunnel: Connect starts the bundled Xray-core (the installer puts `xray.exe`, `wintun.dll` and the geo files next to the app) with the same config the Android build makes. In VPN mode — the default — the core creates its own TUN interface, moves the default routes into it, keeps its own server connection out of it and, on Windows, blocks DNS and IP-version leaks with WFP filters. **The whole system is tunneled**: games, terminals, update services and apps that ignore proxies go through the node too. On Linux the same needs root (`sudo ./sukot`); without administrator/root rights the core falls back to the system proxy at `127.0.0.1:10808` and says so, so Connect never fails just because the interface could not be created. The core stops, and the routes, resolver and proxy are put back, on disconnect and when the window closes.

Windows: a whole-system tunnel needs administrator rights, so at launch the app restarts itself with them (one UAC prompt) when the account belongs to Administrators. That cannot be declared in the executable's manifest — the linker writes its own and merging a second one fails the build — so the app asks Windows itself. A standard account is not prompted at every start: it runs as it is and gets the proxy fallback with a message. The build is not code-signed yet, so SmartScreen may warn before it starts.

Desktop extras: a navigation rail with `Ctrl+1…3` on wide windows, a `Ctrl+K` command palette, a remembered window size and position, and native file dialogs.

## Building & Releasing APKs (GitHub Actions)

Every release APK is signed with the **same** keystore. Android only installs an update when the package name and signing certificate match; otherwise it asks the user to uninstall the installed app first. The release workflow restores one persistent keystore from repository secrets and **fails** when any of them is missing — it never falls back to a debug key in CI.

### Required repository secrets

| Secret | Value |
| --- | --- |
| `KEYSTORE_BASE64` | The PKCS12 keystore, base64-encoded |
| `KEYSTORE_PASSWORD` | The keystore's password |
| `KEY_ALIAS` | The release key's alias |
| `KEY_PASSWORD` | The release key's password |

A new keystore can be produced and encoded with:

```bash
keytool -genkeypair -v -keystore release.p12 -alias sukot \
  -keyalg RSA -keysize 4096 -validity 10950 -storetype PKCS12 \
  -dname "CN=Sukot VPN" -storepass <password> -keypass <password>
base64 -w0 release.p12
```

### Releasing

1. Bump `version:` in `pubspec.yaml` **and** `kAppVersion` in `lib/version.dart` to the same `X.Y.Z` (the workflow fails when they drift).
2. Push the tag `vX.Y.Z` (or the branch `release/vX.Y.Z`), or run the workflow from the Actions tab.
3. The release workflow builds, tests and attaches: the four APKs, `SHA256SUMS`, `SIGNING_CERT.txt`, the Windows installer and the Linux archive.

### Building locally (Android)

```bash
bash scripts/fetch_tor_bridges.sh
(cd worker && npm install --no-package-lock && npm run minify)
flutter pub get
flutter build apk --release --split-per-abi   # or: flutter build apk --release
```

See `.github/workflows/release.yml` for the full toolchain the CI uses (Xray and Psiphon are built from source with the NDK via `scripts/build_xray.sh` and `scripts/build_psiphon.sh`).

### Brand assets

Every launcher, splash, monochrome, status-bar and desktop-window icon is generated from the crowned-king artwork (`assets/images/sukot_avatar.png`):

```bash
python3 scripts/make_sukot_assets.py
```

## License

GNU GPL v3.0 — see [LICENSE](LICENSE). Sukot VPN is a rebrand of [MiliConfig VPN](https://github.com/miladjahani/Milinovpn) by miladjahani.
