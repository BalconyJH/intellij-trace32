# Release process

Build release artifacts from reviewed source using the intended CLion SDK.
Automated tests, API compatibility verification, and interactive IDE acceptance
provide different evidence and should be recorded separately.

## Prepare a version

1. Update `pluginVersion` in `gradle.properties` and the unreleased changelog.
2. Review `pluginSinceBuild`, `pluginUntilBuild`, and `platformVersion`. Widen
   compatibility only after testing the additional IDE builds.
3. Run the Gradle tests, package task, and Plugin Verifier:

   ```shell
   ./gradlew :practice-core:test :intellij-plugin:check :intellij-plugin:buildPlugin
   ./gradlew :intellij-plugin:verifyPlugin
   ```

4. Run the real `t32ls` protocol check when relevant and perform applicable manual
   IDE acceptance checks.
5. Review source, examples, reports, and archive contents for private data.

The wrapper and dependency versions must remain pinned. Verify upstream checksums
when updating the wrapper; update the publication guard's explicit JAR checksum
at the same time. Review dependency verification metadata when dependencies change.

## Inspect the distribution

CI builds the `trace32-toolkit` artifact automatically for pull requests, pushes
to `main`, and version tags. To package another branch on demand, run
[Build local install ZIP](../.github/workflows/sdk-build.yml). Download the artifact
for the unsigned ZIP and SHA-256 sidecar. A local Gradle build writes its ZIP to
`intellij-plugin/build/distributions/`. It contains the integration and core
libraries, descriptors, icon, templates, and
license notices. Tests, tool installers, compiler dependencies, extra Kotlin
runtime libraries, and `t32ls` must not be bundled.

Run the source and archive checks:

```shell
python tools/test_check_repository.py
python tools/check_repository.py --artifact intellij-plugin/build/distributions/trace32-toolkit-0.2.0.zip
```

Use the actual versioned filename produced by the build. Generate and retain a
SHA-256 sidecar for the final ZIP. The packaging workflow does this after the
archive audit. Sanitize raw reports before attaching them to a public release;
logs can contain machine paths.

## Tag and publish

For the first listing, submit the verified ZIP from the release commit's CI
run through the vendor's **Upload plugin** form. Before tagging the next version,
configure `PUBLISH_TOKEN` in the GitHub Actions environment `marketplace`. Use
a permanent token from an account with upload access to `io.github.balconyjh.trace32`.
[JetBrains first publication guide](https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html)

Push a tag such as `v0.2.1` on the reviewed commit for that update. The version
after `v` must equal the Gradle project version. This single push starts the
[release workflow](../.github/workflows/release.yml).

1. Preflight runs workflow linting, repository and wrapper checks, core tests
   on Linux and Windows, IntelliJ platform tests, the real `t32ls` protocol
   test, and Plugin Verifier. The packaging job audits the ZIP, checks its
   embedded plugin ID, version, and IDE build range, then uploads it with a
   SHA-256 sidecar as the `trace32-toolkit` artifact for local installation.
2. Once all preflight jobs pass, the publish job downloads that run's ZIP,
   checks its SHA-256 against the build job's output, and submits those bytes
   to the Stable channel for JetBrains review. The local artifact is available
   as soon as the packaging job finishes, even if Marketplace rejects the upload.
   [Marketplace upload API](https://plugins.jetbrains.com/docs/marketplace/plugin-upload.html)

Release notes should identify tested IDE builds, changes, native versus optional
LSP responsibilities, and known limits.

## Install or roll back

Extract the downloaded Actions artifact. From the extracted directory, verify
the inner ZIP against its sidecar, substituting the actual filename.

```powershell
$zip = Get-Item .\trace32-toolkit-0.2.0.zip
$expected = ((Get-Content -Raw "$($zip.FullName).sha256") -split '\s+')[0]
if ((Get-FileHash $zip.FullName -Algorithm SHA256).Hash -ne $expected) { throw 'Plugin ZIP checksum mismatch' }
```

On Linux, use `sha256sum --check trace32-toolkit-0.2.0.zip.sha256`. In CLion,
select **Settings > Plugins > Install Plugin from Disk**, choose the verified
inner ZIP, and restart the IDE.
For rollback, reinstall a previously verified ZIP through the same manager.
Development uses the separate `runIde` sandbox rather than modifying the active
IDE profile.
