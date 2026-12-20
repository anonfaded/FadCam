# Open source licenses

A screen listing every third-party library in the build, grouped by license, with
the license text available inline. Reached from **Settings → About → Third-party
licenses**.

## What it does

Each license group can be expanded to read the full license text, which is bundled
in the APK under `assets/licenses/`. Nothing is downloaded at runtime.

Most of the dependency tree is Apache-2.0 and the BSD licenses, both of which ask
that their notice accompany the distributed build. Shipping the text with the app
is what satisfies that.

## How it works

```
dependencies
     │
     ▼
license<Variant>Report           (com.jaredsburrows.license plugin)
     │  build/reports/licenses/license<Variant>Report.json
     ▼
prepare<Variant>LicenseAsset     (copies the JSON)
     │  build/generated/licenses/<variant>/open_source_licenses.json
     ▼
LicenseCatalog                   (parse, normalize, group)
     ▼
OpenSourceLicensesFragment       (render)
```

The plugin runs at build time only; there is no runtime dependency and nothing is
fetched at runtime.

### One report per variant

The report is generated for each variant rather than once for the project, so each
APK lists exactly the libraries it contains. Lite does not credit the Full-only
libraries, and a disguised Pro build does not either. Currently:

| Variant | Libraries listed |
|---|---|
| `defaultDebug` | 136 dependencies (+ curated fonts/assets) |
| `liteDebug` | 133 dependencies (+ curated fonts/assets) |

The difference is the Full-only stack (motion detection, forensics, FadRec). Any
new flavor is picked up automatically because the source directory is registered
through `androidComponents.onVariants`.

Generated files go to `build/generated/licenses/<variant>/`, never
`src/main/assets/`, so a build cannot modify tracked files.

## License name normalization

POM authors disagree. The real dependency graph produced **twelve distinct
strings describing only five licenses**:

| Raw string from POMs | Count |
|---|---|
| `The Apache Software License, Version 2.0` | 115 |
| `Apache-2.0` | 5 |
| `The Apache License, Version 2.0` | 4 |
| `Simplified BSD License` | 4 |
| `Apache 2.0` | 3 |
| `Apache License, Version 2.0` | 3 |
| `Play Core Software Development Kit Terms of Service` | 3 |
| `The 3-Clause BSD License` | 2 |
| `Android Software Development Kit License` | 2 |
| `The BSD 3-Clause License` | 1 |

Rendered raw, that is five separate Apache sections and three BSD ones.
`LicenseCatalog.normalize` collapses them to `Apache License 2.0`, `BSD 3-Clause`,
and so on. The canonical list lives in `ORDER`, which also fixes the display
sequence so the dominant license appears first and `Unknown` sorts last.

## Bundled license texts

`LicenseCatalog.assetFor` maps a normalized name to a bundled file. A license with
no text (Play Core terms, Android SDK License) returns `null` and no expandable
body is shown, because those terms are not redistributable.

Current texts:

| File | Bytes |
|---|---|
| `assets/licenses/apache-2.0.txt` | 11 358 |
| `assets/licenses/gpl-3.0.txt` | 35 149 |
| `assets/licenses/bsd-3-clause.txt` | 1 460 |
| `assets/licenses/bsd-2-clause.txt` | 1 267 |

Use canonical plain text, not a fetched web page. The SPDX license list
(`https://raw.githubusercontent.com/spdx/license-list-data/main/text/<SPDX-ID>.txt`)
is the reliable source; `opensource.org/license/...` returns HTML.

## Tests

- `LicenseCatalogTest` — normalization against the exact strings real POMs emit,
  blank/null handling, that every redistributable license resolves to a bundled
  asset, that the generated asset parses and groups, and that the bundled texts
  are plain text rather than HTML.
- `OpenSourceLicensesFragmentTest` — inflates the screen, asserts the first group
  is Apache-2.0, that a group expands and reveals the bundled text, and that every
  group carries a library count.

## Costs

| | |
|---|---|
| Runtime dependency | none |
| Asset size (uncompressed, default flavor) | ~66 KB JSON + ~49 KB license text |
| Added to APK | ~15–25 KB compressed |
| Build cost | resolves the same configurations the app already resolves |

## Curated non-Gradle entries

`LicenseCatalog.load` also adds manually curated entries for assets that the Gradle
report cannot see. These are appended to the same grouped list, and license texts are
bundled under `assets/licenses/`:

| Entry | License | Text asset |
|---|---|---|
| Ubuntu Font Family (`res/font/ubuntu_regular.ttf`) | Ubuntu Font Licence 1.0 | `ubuntu-font-licence-1.0.txt` |
| Material Icons Font (`res/font/materialicons.ttf`) | Apache License 2.0 | `apache-2.0.txt` |
| Doto Font (`assets/doto.ttf`) | SIL Open Font License 1.1 | `ofl-1.1.txt` |
| Nominatim / OpenStreetMap data | ODbL 1.0 | `odbl-1.0.txt` |
| FFmpegKit Full / FFmpeg (Full flavors only) | GPL-3.0 + bundled native notices | `src/full/assets/licenses/ffmpeg-kit-notices.txt` |
| RF-DETR Nano model (Full flavors only) | Apache License 2.0 | `apache-2.0.txt` |

Non-redistributable or online terms (Icons8, Flaticon, LottieFiles, TextStudio,
QRCodeChimp) are listed as external links in the same screen. Native `.so` libraries
that are downloaded later are still described in the asset manifest and the bundled
Flavors' notices file; Gradle-only dependencies are still generated automatically.
