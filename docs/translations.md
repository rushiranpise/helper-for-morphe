# Translations

The app's text lives in [`app/src/main/res/values/strings.xml`](../app/src/main/res/values/strings.xml)
and [`app/src/main/res/values/plurals.xml`](../app/src/main/res/values/plurals.xml). Translations
come from [Crowdin](https://crowdin.com/project/helper-for-morphe), configured by
[`crowdin.yml`](../crowdin.yml) and synced by
[`.github/workflows/crowdin.yml`](../.github/workflows/crowdin.yml).

## Where the text lives

Hardcoded UI text was moved into Android resources in two passes. The second pass (PR #100)
finished the work: static labels, buttons, toasts, notifications, validation errors and
accessibility text now live in `strings.xml` or `plurals.xml` (766 strings and 21 plurals), and
the code reads them with `stringResource(...)`, `pluralStringResource(...)` or `getString(...)`.
No translated locale folder exists yet; the first one arrives from Crowdin.

## How the sync works

The Crowdin project is `helper-for-morphe` (id `967637`). It has 30 target languages and two
source files, `strings.xml` and `plurals.xml`. The repository settings the workflow needs are
already in place:

| Where | What | Notes |
| --- | --- | --- |
| *Settings -> Secrets and variables -> Actions -> Variables* | `CROWDIN_PROJECT_ID` | `967637`. While it is empty the workflow skips every job. |
| *Settings -> Secrets and variables -> Actions -> Secrets* | `CROWDIN_PERSONAL_TOKEN` | Crowdin personal access token with *Source files & strings* and *Translations* at Read and Write. |

`crowdin.yml` writes each file to `app/src/main/res/values-%android_code%/%original_file_name%`,
so both files keep their own name inside the locale folder. `languages_mapping.android_code`
names the Android folder for every target language, because Crowdin's own Android codes are
regional (`de-rDE`, `fr-rFR`): German becomes `values-de`, French `values-fr`, Portuguese
(Brazil) `values-pt-rBR`, Portuguese (Portugal) `values-pt`, Simplified Chinese `values-zh-rCN`,
Traditional Chinese `values-zh-rTW`, and so on. A target added in Crowdin needs a row in that
mapping before its export uses the right folder.

What runs when:

| When | What |
| --- | --- |
| A push to `master` that changes `values/strings.xml`, `values/plurals.xml`, `crowdin.yml` or the workflow | Upload sources: Crowdin learns what there is to translate |
| Nightly at 04:23 UTC, or *Run workflow* | Download translations and open a pull request on the `l10n` branch |
| A manual run with **seed_translations** ticked | Also upload existing locale files from this repository to Crowdin, for a language the project does not have yet |

The merge job runs in the same workflow, because a pull request opened with `GITHUB_TOKEN`
starts no other workflow runs. It finds the open pull request from `l10n` and squash merges it
when the check passes: every changed file must be `values-<code>/strings.xml` or
`values-<code>/plurals.xml`, and every file still in the tree must hold at least one `<string` or
`<plurals` resource. An empty file is refused because it would wipe a language rather than add
to it. The guard checks only paths and that files are not empty, not the translated text itself.

## Adding a language

1. Add the target language to the Crowdin project.
2. Add its row to `languages_mapping.android_code` in `crowdin.yml`, with Crowdin's language
   code on the left and the Android folder code on the right. Without it Crowdin falls back to
   its regional code and writes a folder Android does not use (`values-de-rDE`).
3. Wait for the nightly sync, or run the workflow by hand. The translation arrives as
   `app/src/main/res/values-<code>/strings.xml` and `plurals.xml`, and the pull request merges
   automatically when the guard passes.

The locale folder does not have to exist first: the first translation for a language creates it.
