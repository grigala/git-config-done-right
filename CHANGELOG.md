<!-- Keep a Changelog guide -> https://keepachangelog.com -->

# Git Config Done Right Changelog

## [Unreleased]

## [1.0.0] - 2026-12-03

### Added

- Git config profiles (name, email, signing key, SSH command, … in plain gitconfig syntax), shared across projects.
- Per-project profile selection from the status bar, the Git menu, or Settings | Tools | Git Config Profiles.
- Profiles are applied via `include.path` in each repository's `.git/config`, so command-line git uses them too.

[Unreleased]: https://github.com/grigala/git-config-done-right/compare/v1.0.0...HEAD
[1.0.0]: https://github.com/grigala/git-config-done-right/commits/v1.0.0
