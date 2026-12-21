# Releasing test builds (APK via GitHub Releases)

No update code lives in the app (the app has no INTERNET permission by design). Updates come from GitHub Releases;
**Obtainium** on the phone watches the repo and installs new APKs.

## One-time setup
1. Repo → Settings → Secrets and variables → Actions → *New repository secret*, twice:
   - `DOMPETIN_KEYSTORE_B64` = contents of `DOMPETIN_KEYSTORE_B64.txt`
   - `DOMPETIN_KEYSTORE_PASSWORD` = contents of `DOMPETIN_KEYSTORE_PASSWORD.txt` (key alias is `dompetin`)
2. Keep the `.jks`/txt files out of git (never commit them). Losing the key means the next build cannot update over an installed one (uninstall first).
3. Phone: install Obtainium → *Add App* → `https://github.com/elevenBEEt/Dompetin` → tick *Include prereleases* (our builds are marked pre-release).

## Each release
1. Bump `versionName`/`versionCode` in `android/app/build.gradle.kts`, add a `## <version> – date` section to `CHANGELOG.md`.
2. Merge to the default branch, then tag: `git tag v<versionName> && git push origin v<versionName>`.
3. `.github/workflows/release-apk.yml` runs `scripts/check.sh` + app unit tests, then publishes `dompetin-<versionName>-debug.apk`.
   The tag must equal `v<versionName>` or the job stops.

## Notes
- These are **debug-type** test builds (application id `…dompetin.debug`) signed with the shared test key. A real release build (minified, own production key, different id) is a later decision.
- The first build signed with the shared key cannot update over an APK signed with an older debug key: uninstall once.
- The workflow has not been run yet; the first tag is its first real test.
