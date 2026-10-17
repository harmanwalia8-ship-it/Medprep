# Medprep Next: independent Android installation and private signing

**Purpose:** Keep the original `Medprep` app installed and add an independently signed, non-debuggable preview called **Medprep Next** on the same device.

## Identity and compatibility

| | Original | Preview |
| --- | --- | --- |
| Launcher name | Medprep | Medprep Next |
| Android application ID | `app.qbankpractice` | `app.qbankpractice.next` |
| Version | Existing user's installed build | `1.9.0-rc1-next (10900)` |
| Signer | Older app's signer | Distinct private Medprep Next key |
| Data | Original app-private database/storage unchanged | Separate private database/storage, empty on first install |

The preview is built as the Android **`next`** build type derived from `release` with `isDebuggable=false` and an intentionally separate app ID. The `debug` build (`app.qbankpractice.dev`) is a third, unrelated test identity and should not be mistaken for Medprep Next.

## Private-key safety

- The owner has a **newly generated JKS** and a separate credential text file delivered privately in this conversation, not stored in Git. The keystore's alias is `medprep-next` and its password is private.
- **Never commit the JKS, its base64 encoding, passwords, access tokens or the credential file to this repository.**
- All future `app.qbankpractice.next` updates must use the same JKS (or an explicitly supported key-rotation path) and increasing Android `versionCode`. A different key cannot update an existing install.
- Store copies of the keystore and passwords in two secured locations. Losing this JKS prevents normal future APK updates to that app identity.

## Build without the secret in GitHub

CI builds the native Android project, runs the QBank and storage tests and `gradle :app:assembleNext`. The `next` APK is intentionally **unsigned** in CI and uploaded as `Medprep-Next-unsigned-for-private-signing`. To sign locally, install Java and Android SDK Build Tools (apksigner), download the verified CI artifact, and run:

```bash
# Supply passwords through your private environment, not command line literals.
export MP_PRIVATE_KEY_PASS='YOUR_PRIVATE_KEY_PASSWORD'
apksigner sign \
  --ks Medprep-Next-private-signing-key.jks \
  --ks-type JKS --ks-key-alias medprep-next \
  --ks-pass env:MP_PRIVATE_KEY_PASS --key-pass env:MP_PRIVATE_KEY_PASS \
  --v2-signing-enabled true --v3-signing-enabled true \
  --debuggable-apk-permitted false \
  --out Medprep-Next-signed.apk app-next-unsigned.apk
apksigner verify --verbose --print-certs --min-sdk-version 26 Medprep-Next-signed.apk
```

Compare the resulting APK's certificate SHA-256 to the owner's **private signing credentials file** before installing. This last comparison is a different check from code compilation.

## What was verified

- CI passed QBank scanner, JavaScript regressions, archive/corruption Robolectric tests, PDF parser smoke tests and Android assembly on the parallel app build.
- The native Android build verified the *unsigned* `next` APK's `app.qbankpractice.next` ID, `1.9.0-rc1-next (10900)` version, `Medprep Next` launcher label and essential packaged JS/PDF.js assets.
- Its privately signed APK was checked offline by the official SDK `apksigner`: v2 and v3 signatures verified on API 26+, the signing certificate SHA-256 matched the separate JKS, and the APK ZIP and required offline study assets passed integrity checks.
- **Not verified:** actual installation and launch on user's phone, Google OAuth account authorization, real PDF/HTML imports, cloud phone↔tablet convergence and UI behavior on physical devices. These must not be treated as passing merely because CI did.

The app uses Android's package isolation. **Do not uninstall the original Medprep** to install the new one. The two apps can be installed concurrently and store their data independently.
