# Git Config Done Right

[![Build](https://github.com/grigala/git-config-done-right/actions/workflows/build.yml/badge.svg)](https://github.com/grigala/git-config-done-right/actions/workflows/build.yml)

<!-- Plugin description -->
Use a different git identity per project: work email with a GPG key for GitLab, the same email with another
signing key for GitHub, your private account for side projects, and so on.

- Define profiles once in **Settings | Tools | Git Config Profiles**, in plain gitconfig syntax:
  `user.name`, `user.email`, `user.signingkey`, `commit.gpgsign`, `gpg.format`, `core.sshCommand`, …
- Pick the profile for the current project from the **status bar**, the **Git** menu, or the settings page.
- The profile is added as an `include.path` to every repository's local `.git/config`, so it is used by **command-line git too**, and it overrides your global `~/.gitconfig` without modifying it.

<!-- Plugin description end -->

## Installation

- **From disk (offline):** download `git-config-done-right-<version>.zip` from the
  [latest release](https://github.com/grigala/git-config-done-right/releases/latest), then
  <kbd>Settings</kbd> > <kbd>Plugins</kbd> > <kbd>⚙️</kbd> > <kbd>Install Plugin from Disk…</kbd> and select the ZIP
  as is (don't unpack it).
- **From JetBrains Marketplace:** <kbd>Settings</kbd> > <kbd>Plugins</kbd> > <kbd>Marketplace</kbd> > search for
  "Git Config Done Right" (once published).

Requires IntelliJ-based IDEs 2026.2 or newer with the bundled Git plugin enabled.

## How it works

Each profile is written to `~/.config/git-config-done-right/profiles/<name>.<id>.gitconfig`. Selecting a profile
for a project adds exactly one `include.path` entry pointing at that file to each repository of the project;
switching profiles replaces it and selecting *Global* removes it. Your own `include.path` entries and other local
settings are never touched. Renaming a profile leaves a redirect at the old path, so repositories of projects that
are currently closed keep working.

## Development

| Task                               | Command                                                  |
|------------------------------------|----------------------------------------------------------|
| Run a sandbox IDE with the plugin  | `./gradlew runIde`                                       |
| Run the tests                      | `./gradlew test`                                         |
| Build the installable ZIP          | `./gradlew buildPlugin` → `build/distributions/*.zip`    |
| Check compatibility with real IDEs | `./gradlew verifyPlugin` (downloads IDEs, takes a while) |

### Continuous integration

- **`build.yml`** runs on every push to `main` and every pull request: tests, plugin structure checks, the Plugin
  Verifier, and uploads the plugin ZIP as a workflow artifact.
- **`release.yml`** runs when a `v*` tag is pushed. It builds the plugin with the version from the tag, creates a
  GitHub release with the ZIP attached (for offline installation), and publishes to JetBrains Marketplace if the
  `PUBLISH_TOKEN` secret is set. Tags with a suffix (`v1.1.0-beta.1`) become pre-releases on the `beta` channel.

### Releasing

1. In `CHANGELOG.md`, move the entries under `## [Unreleased]` to a new `## [1.2.0]` section, e.g. with
   `./gradlew patchChangelog -Pversion=1.2.0`, and commit.
2. Tag and push: `git tag v1.2.0 && git push origin v1.2.0`.

### Repository secrets

| Secret                                                     | Needed for                                          |
|------------------------------------------------------------|-----------------------------------------------------|
| `PUBLISH_TOKEN`                                            | Publishing to Marketplace ([create a token][token]) |
| `CERTIFICATE_CHAIN`, `PRIVATE_KEY`, `PRIVATE_KEY_PASSWORD` | Optional author signing ([guide][signing])          |

The very first version must be uploaded to Marketplace manually via the web UI; later versions are published by CI.

[token]: https://plugins.jetbrains.com/author/me/tokens
[signing]: https://plugins.jetbrains.com/docs/intellij/plugin-signing.html
