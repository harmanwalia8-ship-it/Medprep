# Upgrade safety requirements

**Do not uninstall the already installed Medprep APK.** Reinstalling or clearing app data may delete your IndexedDB PDFs and test history.

Original package found in APK DEX: app.qbankpractice.
Original WebView origin found in DEX: https://appassets.androidplatform.net/index.html.
APK signing certificate SHA-256:
7B:DB:8B:F1:3D:58:72:F1:C5:46:25:45:77:B4:E5:2D:E8:79:19:48:A8:2A:81:5D:EC:BC:F1:77:16:60:1D:38

A replacement signed APK must preserve all three:
1. the application ID,
2. the certificate/signing lineage (verify with keytool / apksigner),
3. the WebView origin.

Provided medprep-signing-key-1.jks remains **outside** the repository (no password or alias has been supplied). The user permits placing it in the private repository, but keeping it out of source control is safer and does not prevent signed builds.

Before installing an update, create a v1.8.1 progress sync/backup file in Drive. Unlike full archive backups planned for Phase 2, the existing sync **does not include imported PDFs**; keep a copy of each source PDF separately until PDF archive backup has been tested.

Phase 1 does not yet contain full original-PDF Drive sync or a verified upgrade APK.
