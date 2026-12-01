# Publishing on F-Droid

Everything F-Droid needs is in this repository:

| What | Where |
|---|---|
| Store texts (Arabic and English) | `fastlane/metadata/android/{ar,en-US}/` (title, short and full description, changelogs) |
| Icon, feature graphic, phone and TV screenshots | `fastlane/metadata/android/*/images/` (made by the **Screenshots** workflow) |
| Build recipe (draft) | `fdroid/app.mosalsalat.yml` |

## What the F-Droid build does differently

The app builds from source with plain Gradle; no Google services, no proprietary libraries.
The recipe passes three Gradle properties:

- `appVersionCode=N`: the version (on GitHub Actions it comes from the run number; without
  it, from the `v1.0.N` tag being built).
- `selfUpdate=false`: no in-app updates from GitHub (F-Droid delivers updates), and the
  "Check for updates" buttons are hidden. The recipe also removes the install permission.
- `unsigned=true`: F-Droid signs the APK with its own key. The shared key in `app/keystore/`
  is not used (the recipe deletes it before building).

Anti-feature: **NonFreeNet**, because videos play from YouTube and artwork comes from TMDB.
There is no tracking and no account.

Note: an F-Droid build is signed with F-Droid's key, so it can't update a version installed
from GitHub Releases (or the other way round). Uninstall first when switching.

## Submitting

1. Make sure the release to publish is tagged `v1.0.N` on `main` and set `versionName`,
   `versionCode`, `commit` and `CurrentVersion*` in `fdroid/app.mosalsalat.yml` to it.
2. Add a changelog `fastlane/metadata/android/en-US/changelogs/N.txt` (and `ar/`) for it.
3. Fork <https://gitlab.com/fdroid/fdroiddata>, copy the recipe to
   `metadata/app.mosalsalat.yml`, and open a merge request ("New app: Mosalsalat").
   Optionally test first: `fdroid readmeta`, `fdroid lint app.mosalsalat`,
   `fdroid build -v -l app.mosalsalat`.
4. The F-Droid reviewers check the build and may suggest changes to the recipe.

Alternatively, [IzzyOnDroid](https://apt.izzysoft.de/fdroid/) can list the APKs from GitHub
Releases as they are (faster; it keeps the in-app updater and GitHub signature): open an
issue at <https://gitlab.com/IzzyOnDroid/repo/-/issues> with the repository link.
