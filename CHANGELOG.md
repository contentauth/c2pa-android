# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Until the 1.0.0 version is released, breaking changes bump the minor version (incrementing the `x` in `0.x.0`) and everything else bumps the patch version (incrementing the `y` in `0.x.y`). Each release names the c2pa-rs version it pins, since that decides which C2PA features, formats and fixes are available.

## [Unreleased]

<!-- Hand-written notes for the next release go here, chiefly migration
guidance for breaking changes. The per-change lines are generated from
commit subjects when the release is made; do not add them by hand.
When a change moves c2paVersion, summarise what consumers gain or must
change under ### Changes from c2pa-rs; the release adds the c2pa-rs
entries and fails without the summary. -->

## [0.1.2](https://github.com/contentauth/c2pa-android/compare/0.1.1...0.1.2)
_25 November 2026_

Pins [c2pa-rs v0.92.2](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.92.2).

The same code as 0.1.1, published again as the first immutable release: its notes, AAR and attestations cannot be changed after publishing.

## [0.1.1](https://github.com/contentauth/c2pa-android/compare/0.1.0...0.1.1)
_18 November 2026_

Pins [c2pa-rs v0.92.2](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.92.2).

### Other

* *(ci)* Attest build provenance and SBOM for releases ([#147](https://github.com/contentauth/c2pa-android/pull/147))

### Updated dependencies

* Track c2pa-rs v0.92.2 ([#168](https://github.com/contentauth/c2pa-android/pull/168))

## [0.1.0](https://github.com/contentauth/c2pa-android/compare/0.0.18...0.1.0)
_12 November 2026_

Pins [c2pa-rs v0.92.0](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.92.0).

The same code as 0.0.18, released again as 0.1.0 because 0.0.18 has breaking changes, which bump the minor version. See [0.0.18](#0018) for what changed and how to upgrade.

## [0.0.18](https://github.com/contentauth/c2pa-android/compare/0.0.17...0.0.18)
_12 November 2026_

Pins [c2pa-rs v0.92.0](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.92.0).

### Upgrading

* c2pa-rs 0.92 removed the C calls behind several Kotlin APIs, so they are gone:
  * `C2PA.loadSettings`, `C2PA.loadSettingsResult` and `Signer.loadSettings`. Build a `C2PASettings` with `C2PASettings.create().updateFromString(...)`, create a context with `C2PAContext.fromSettings(settings)`, and create readers and builders from that context.
  * `Signer.fromSettingsJson` and `Signer.fromSettingsToml`. A signer configured in settings now lives on the context: create the builder with `Builder.fromJson(manifestJSON, settings)` or `Builder.fromContext(C2PAContext.fromSettings(settings))`, and sign with `Builder.signWithContext(format, source, dest)`.
  * `Builder.dataHashedPlaceholder(reservedSize, format)`. Use `placeholder(format)`.
  * `Builder.signDataHashedEmbeddable(signer, dataHash, format, asset)`. Use `setDataHashExclusions`, `updateHashFromStream`, then `signEmbeddable(format)`, on a builder whose context carries the signer (`C2PAContextBuilder.setSigner`). A hash computed by the caller is no longer accepted.
  * The static `Builder.formatEmbeddable(format, manifestBytes)`. Use `composeManifest(format, manifestBytes)` on a builder; a caller holding only manifest bytes can use a builder created from `C2PAContext.create()`.

### Documented

* Add versioned Android API documentation ([#158](https://github.com/contentauth/c2pa-android/pull/158))
* Fix the versioned documentation pipeline ([#161](https://github.com/contentauth/c2pa-android/pull/161))
* Update security reporting ([#160](https://github.com/contentauth/c2pa-android/pull/160))
* Remove the remaining mention of HackerOne and fix links that broke the documentation build ([#163](https://github.com/contentauth/c2pa-android/pull/163))

### Other

* [**breaking**] Migrate off the C API calls removed in c2pa-rs 0.92 ([#166](https://github.com/contentauth/c2pa-android/pull/166))

### Updated dependencies

* [**breaking**] Track c2pa-rs v0.92.0 ([#166](https://github.com/contentauth/c2pa-android/pull/166))

## [0.0.17](https://github.com/contentauth/c2pa-android/compare/0.0.16...0.0.17)
_28 October 2026_

Pins [c2pa-rs v0.91.7](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.91.7).

### Updated dependencies

* Track c2pa-rs v0.91.7 ([#157](https://github.com/contentauth/c2pa-android/pull/157))

## [0.0.16](https://github.com/contentauth/c2pa-android/compare/0.0.15...0.0.16)
_26 October 2026_

Pins [c2pa-rs v0.91.6](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.91.6).

### Updated dependencies

* Track c2pa-rs v0.91.6 ([#159](https://github.com/contentauth/c2pa-android/pull/159))

## [0.0.15](https://github.com/contentauth/c2pa-android/compare/0.0.14...0.0.15)
_18 October 2026_

Pins [c2pa-rs v0.91.3](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.91.3).

### Fixed

* *(jni)* Stop dereferencing the opaque `C2paStream` handle ([#150](https://github.com/contentauth/c2pa-android/pull/150))

### Updated dependencies

* Track c2pa-rs v0.91.3 ([#156](https://github.com/contentauth/c2pa-android/pull/156))

## [0.0.14](https://github.com/contentauth/c2pa-android/compare/0.0.13...0.0.14)
_07 October 2026_

Pins [c2pa-rs v0.91.2](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.91.2).

### Fixed

* *(ci)* Stop `crashpad_handler` after the instrumented tests ([#152](https://github.com/contentauth/c2pa-android/pull/152))

### Updated dependencies

* Track c2pa-rs v0.91.2 ([#153](https://github.com/contentauth/c2pa-android/pull/153))

## [0.0.13](https://github.com/contentauth/c2pa-android/compare/0.0.12...0.0.13)
_05 October 2026_

Pins [c2pa-rs v0.91.1](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.91.1).

### Upgrading

* From c2pa-rs 0.91, signing verifies the manifest it has just signed and fails if the first action is not `c2pa.created` (a new asset, with a `digitalSourceType`) or `c2pa.opened` (derived from a parent ingredient). Declare that action in the manifest's `c2pa.actions` assertion, or call `Builder.setIntent(...)` and let the builder add it.
* `Signer.fromSettingsJson`, `Signer.fromSettingsToml` and `Signer.loadSettings` are deprecated, and are removed in 0.0.18. Set the signer on the context and sign with `Builder.signWithContext(format, source, dest)`.
* Every failure in the native layer now throws `C2PAError`; none throws a bare `RuntimeException`. An exception thrown inside a stream or signer callback reaches the caller as itself, where it used to be wrapped in a `RuntimeException` or lost.

### Added

* *(builder)* Sign with the context's signer through `Builder.signWithContext`, and deprecate the settings signer ([#119](https://github.com/contentauth/c2pa-android/pull/119))

### Fixed

* *(build)* Recognise the renamed c2pa-rs release-candidate tag namespace ([#141](https://github.com/contentauth/c2pa-android/pull/141))
* *(ci)* Stop requesting the removed legacy `tools` Android SDK package ([#142](https://github.com/contentauth/c2pa-android/pull/142))
* *(test)* Add a created action to the web-service signer test manifest ([#146](https://github.com/contentauth/c2pa-android/pull/146))
* *(jni)* Keep callbacks safe when a signer or context is closed mid-operation, and rethrow exceptions thrown inside callbacks ([#124](https://github.com/contentauth/c2pa-android/pull/124))
* *(jni)* Raise `C2PAError` on every JNI error path, validate arguments, and fix 64-bit truncation on the 32-bit ABIs ([#127](https://github.com/contentauth/c2pa-android/pull/127))
* *(jni)* Bridge strings as standard UTF-8, so characters outside the Basic Multilingual Plane such as emoji survive ([#128](https://github.com/contentauth/c2pa-android/pull/128))
* *(jni)* Check every JNI call in the HTTP resolver, and raise `C2PAError` on the last raw failure paths ([#129](https://github.com/contentauth/c2pa-android/pull/129))

### Other

* *(ci)* Bump actions to their current majors ([#145](https://github.com/contentauth/c2pa-android/pull/145))

### Updated dependencies

* Track c2pa-rs v0.90.22 ([#137](https://github.com/contentauth/c2pa-android/pull/137))
* [**breaking**] Track c2pa-rs v0.91.1 ([#149](https://github.com/contentauth/c2pa-android/pull/149))

## [0.0.12](https://github.com/contentauth/c2pa-android/compare/0.0.11...0.0.12)
_10 September 2026_

Pins [c2pa-rs v0.90.0](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.90.0).

### Fixed

* *(build)* Set the Java version in one place, which fixes JitPack builds ([#139](https://github.com/contentauth/c2pa-android/pull/139))

## [0.0.11](https://github.com/contentauth/c2pa-android/compare/0.0.10...0.0.11)
_08 September 2026_

Pins [c2pa-rs v0.90.0](https://github.com/contentauth/c2pa-rs/releases/tag/c2pa-v0.90.0).

### Upgrading

* `C2PA.readFile`, `C2PA.read`, `C2PA.signFile` and `C2PA.sign` lose their `dataDir` or `resourcesDir` parameter. Drop the argument; to extract a resource, use `Reader.resource(uri, to)`.
* `C2PA.readIngredientFile` is removed. Add an ingredient from its asset with `Builder.addIngredient(ingredientJSON, format, source)`, or from an ingredient archive with `Builder.addIngredientFromArchive`.
* `C2PA.readFile` and `C2PA.signFile` take the format from the file extension, and fail for an extension c2pa-rs does not recognise.
* Settings loaded with `C2PA.loadSettings` no longer reach `Reader.fromStream`, `C2PA.readFile`, `C2PA.signFile` or `Builder.fromArchive`, which now start from a default context. Pass the settings to a `C2PAContext` (`C2PAContext.fromSettings`, or `C2PAContextBuilder.setSettings`) and create readers and builders from that context with `fromContext`, or the default settings apply, including for trust and verification.

### Added

* *(context)* Add `C2PAContextBuilder` for configuring a `C2PAContext`, and `C2PAContext.cancel()` for stopping operations in flight ([#97](https://github.com/contentauth/c2pa-android/pull/97))
* *(builder)* Add two-pass embeddable signing and fragmented BMFF Merkle hashing ([#98](https://github.com/contentauth/c2pa-android/pull/98))
* *(builder)* Add `Builder.setBasePath`, `supportedMimeTypes` on builders and readers, and ingredient archives ([#99](https://github.com/contentauth/c2pa-android/pull/99))
* *(context)* Add progress and HTTP resolver callbacks, with an OkHttp-backed resolver ([#103](https://github.com/contentauth/c2pa-android/pull/103))
* *(reader)* Add `Reader.crJSON()`, and create a builder from an archive through a context ([#108](https://github.com/contentauth/c2pa-android/pull/108))

### Documented

* Change relative URLs to absolute so they resolve on the documentation site ([#112](https://github.com/contentauth/c2pa-android/pull/112))

### Other

* [**breaking**] Migrate `Reader` and `Builder` fully to streams, and remove the deprecated FFI calls ([#102](https://github.com/contentauth/c2pa-android/pull/102))
* *(ci)* Track the c2pa-rs stable and release-candidate lines ([#131](https://github.com/contentauth/c2pa-android/pull/131))

### Updated dependencies

* Track c2pa-rs v0.90.0 ([#108](https://github.com/contentauth/c2pa-android/pull/108))

Releases before 0.0.11 are listed on [GitHub Releases](https://github.com/contentauth/c2pa-android/releases).
