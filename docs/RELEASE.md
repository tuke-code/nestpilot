# Jiqiao releases

This file describes how Jiqiao publishes its APK. The upstream Nestbox release
design is in [`docs/specs/release.md`](specs/release.md); it remains the
reference for the shared native build and reproducibility notes.

## Workflows

- `.github/workflows/ci.yml` runs the Rust checks (`rust`) and the native +
  Android debug build (`apk`) on pushes to `main`, pull requests, and manual
  dispatch.
- `.github/workflows/release.yml` runs for `v*` tags (and manual dispatch). It
  builds the unsigned release APK with the same pinned toolchain as upstream,
  signs it in CI with the Jiqiao release key, records `SHA256SUMS`, and
  publishes the GitHub Release.

The workflow/check names mirror upstream: `CI / rust`, `CI / apk`, and
`Release / apk`.

## Signing

The release private key is a 4096-bit RSA PKCS#12 key
(`CN=Jiqiao, OU=Jiqiao, O=Jiqiao, C=CN`, alias `jiqiao`, valid until 2054).
Only its public certificate and fingerprint are in this repository:

- `keys/jiqiao-release-cert.pem`
- `keys/jiqiao-apk-signing.sha256`

Certificate SHA-256:
`7b46213d0ba586ea7459519186a29a7b2cd9c394dda1c4023b635c34d1031be2`.

GitHub Actions reads the private material from repository secrets:

| Secret | Value |
|---|---|
| `JIQIAO_KEYSTORE_BASE64` | base64 of the PKCS#12 keystore |
| `JIQIAO_KEYSTORE_PASSWORD` | keystore password |
| `JIQIAO_KEY_ALIAS` | `jiqiao` |
| `JIQIAO_KEY_PASSWORD` | key password |

The maintainer keeps an offline copy of the keystore and its password. Do not
commit them. If the key is lost, future APKs can no longer update installed
Jiqiao apps; users would have to uninstall and lose their virtual-phone data.

## Publishing a version

1. Bump `versionName` (`1.0.0` is `10000` in `versionCode`) in
   `app/build.gradle.kts` and update `PILOT_VERSION` in `PilotData.kt`.
2. Add `docs/releases/<version>.md`.
3. Commit and push to `main`; wait for `CI / rust` and `CI / apk`.
4. Create and push an annotated tag:

   ```sh
   git tag -a v1.0.0 -m "Jiqiao 1.0.0"
   git push origin v1.0.0
   ```

5. The `Release / apk` workflow builds and signs the APK and publishes the
   release with `jiqiao-<version>.apk` and `SHA256SUMS`.

The upstream helper `python3 tools/nb.py release build <version>` creates the
unsigned release APK at
`build/release/<version>/nestbox-<version>-unsigned.apk` (it retains the
upstream filename). The release workflow renames the signed output to
`jiqiao-<version>.apk`.
