# Apon AI — Phase 8 APK Verification Report

**Project:** Apon AI (আপন AI) · **Package:** `com.aponai.assistant`
**Date:** 2026-12-18 · **Verified APK:** `1.6.5` (`versionCode 65`)

---

## 1. Verified APK Identity

| Property | Value |
| --- | --- |
| Built file | `app/build/outputs/apk/debug/app-debug.apk` |
| Preserved copy | `/storage/emulated/0/Download/AponAI-1.6.5-debug.apk` (identical SHA-256) |
| Package / applicationId | `com.aponai.assistant` |
| versionCode | `65` |
| versionName | `1.6.5` |
| minSdk / targetSdk / compileSdk | `26` / `34` / `35` |
| Size | 129,152,282 bytes |
| SHA-256 | `35f72506f5fdb7830f5ebf39f883d7635b96df9c0e1de73cab8445bce8612fd1` |
| Zip integrity (`unzip -t`) | **PASS** (exit 0) |
| Native ABIs | includes `arm64-v8a` (relevant for the Xiaomi device) |

Command used for identity:

```bash
aapt2 dump badging app-debug.apk
# package: name='com.aponai.assistant' versionCode='65' versionName='1.6.5' ...
```

## 2. Installability and On-Device Verification

| Check | Result | Evidence |
| --- | --- | --- |
| Installable on the target device | **PASS** | Installed as an update through the system Package Installer (no uninstall, no data clear) |
| Installed build identity | **PASS** | Installer: “Apon AI · Version: 1.6.5”; in-app Settings: `update: 1.6.5 (65)` |
| Launch after install | **PASS** | Cold start → Main Home (Local Mode), no crash |

## 3. Signing

| Check | Result | Evidence |
| --- | --- | --- |
| APK is signed | **PASS (inferred from install)** | Android refuses unsigned APKs; this one installed and launched |
| Signature scheme | v2+ (no v1 `META-INF/*.RSA/.SF`) | `unzip -l` shows no v1 signature files |
| Exact signer certificate fingerprint from the APK | **BLOCKED** | `apksigner` is not available in this environment |
| Debug keystore certificate | Recorded | `~/.android/debug.keystore`, alias `androiddebugkey`, `CN=Android Debug`, SHA256withRSA, cert SHA-256 `FC:F0:A9:B4:1A:2D:08:9A:7C:CE:A0:F1:80:DE:F6:00:9C:C0:3D:52:AC:BD:50:F1:1D:AC:01:E4:93:3C:2C:A1` |
| Signature continuity | **PASS** | Successive in-place updates 1.6.2 → 1.6.4 → 1.6.5 were accepted by Android, which requires an identical signing certificate |

## 4. Preserved APKs (none overwritten or mislabeled)

| APK | versionCode / versionName | SHA-256 |
| --- | --- | --- |
| `./AponAI-debug.apk` | 62 / 1.6.2 | `1c750e852ee76575facb6995ee74f88b98c5947326784ea1dcd8a375a8d227b4` |
| `Download/AponAI-1.6.4-debug.apk` | 64 / 1.6.4 | `b24ea7f186d6c7fddc3386eea251ae6452f6969669374497b0676e06857a2e1b` |
| `Download/AponAI-1.6.5-debug.apk` + `app/build/outputs/apk/debug/app-debug.apk` | 65 / 1.6.5 | `35f72506f5fdb7830f5ebf39f883d7635b96df9c0e1de73cab8445bce8612fd1` |

The APK was **not** published, shared or uploaded anywhere.

## 5. Remaining Risks

- The exact signer fingerprint could not be printed without `apksigner`; continuity is proven by the successful update chain rather than by a certificate dump.
- This is a **debug** build signed with the local debug key; it is not a release/production artifact.
- Device verification covers one physical device (Xiaomi `22101317C`, Android 14); other devices/API levels were not tested.
