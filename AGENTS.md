# Robocode agent guidance

## Releases

Before preparing or publishing a release, read [`release.md`](release.md) completely. It is the authoritative release procedure and credential guide.

- Run Gradle on Java 17 or newer. The modules are compiled with a Java 8 toolchain, so the setup JAR runs on Java 8 and newer. Do not run Gradle itself on Java 8.
- The tests are compiled and run with Java 17 or newer, as JUnit 6 needs it, so no automated test runs on Java 8.
- Always try the built Robocode on Java 8 and on the newest Java before publishing, as described in Step 4 of `release.md`. `./gradlew release` publishes right after building, so do it before running that task.
- `./gradlew release` performs the local release flow: pre-flight checks, build, Maven Central publishing, Chocolatey publishing on Windows, GitHub Release creation, SourceForge publishing (setup JAR, README.md, default download, `version.html`, and the API documentation), and the blog post HTML. A failing step does not stop the independent steps, but nothing is published if the pre-flight checks fail. A summary at the end lists the results and the manual steps (posting on Blogger and SourceForge news).
- With the local release, push `main` without creating the version tag. `gh release create` makes the tag on GitHub from HEAD, and the release fetches it; pushing the tag first starts the release workflow, which publishes too.

## Website

The Robocode website, https://robocode.sourceforge.io/, is the SourceForge project web of the `robocode` project. It is not in this repository, so edit it on the server.

- Connect with SFTP to `web.sourceforge.net` with the user `sourceforgeUsername` from `~/.gradle/gradle.properties` and the SSH key `~/.ssh/sourceforge` (or `sourceforgeSshKey`), as the release does. The site is in `/home/project-web/robocode/htdocs/`.
- `index.php` is the front page: one file with inline CSS. It shows the latest classic Robocode version from `version/version.html`, which the release writes. It links to both classic Robocode and Tank Royale, incl. ranked play: LiteRumble (https://rumble.robowiki.net/) for classic Robocode and Tank Royale Rumble (https://robocode.dev/rumble/) for Tank Royale.
- `docs/robocode/` is the API documentation (javadoc of `robocode.api`). `./gradlew updateSourceForgeJavadoc`, also part of the release, replaces it and keeps the one before as `docs/robocode_old/`. `docs/ReadMe.html` is the classic Robocode ReadMe.
- Download a page and read all of it before changing it, and keep a copy of the version on the server, e.g. `index.php.YYYY-MM-DD.bak`, before uploading a new one. Do not overwrite older backups.
- The pages are cached for up to an hour (`Cache-Control: max-age=3600`), so a change may not show at once. Add a query string, e.g. `?v=2`, to see the new version.
- SourceForge blocks SSH from an IP for a while after many connections in a short time (both `web.sourceforge.net` and `frs.sourceforge.net` then time out on port 22). Put many SFTP commands in one batch instead of one connection per command, and do not test SFTP tasks in tight loops.
- SFTP cannot delete a directory tree; `sourceForgeRemoveTree` in `build.gradle.kts` lists and deletes it one level at a time. On Windows, run Gradle with `MSYS_NO_PATHCONV=1` from Git Bash when passing a server path like `/home/...` as a property, or Git Bash turns it into a Windows path.
- The downloads are on `frs.sourceforge.net` in `/home/frs/project/robocode/robocode/`, one directory per version with the setup JAR and `README.md`.
- Docker publishing is deliberately separate from the release task. Publish the RoboRumble image (`zamboch/roborumble`) with `./gradlew dockerPush` only when it is explicitly required.
- Pushing a `v*` version tag triggers the GitHub Actions release workflow. Update `gradle.properties` and `versions.md` before creating the tag.
- Never run publishing or release commands unless the user explicitly authorizes the external release.
