# VocabularyTrainerAndroid

ARM64 Android client for VocabularyTrainer. The two sibling projects compile the same Rust interface, SQLite schema, scheduler, grammar corpus, lexicon and sync merge code. Word definitions open on tap. Android uses its own private SQLite database and connects to the household SMB share over Wi-Fi. Imports from RivPlayer take place on the computer.

![Menu with sync](docs/screenshots/menu-sync.jpg)

## Studying

![Dictionary card on tap](docs/screenshots/tap-try.jpg)

- **Same FSRS-7 engine as the desktop.** Short intraday steps drill fresh and missed words the same day; graduated cards spread with deterministic fuzz. Rating buttons preview their intervals with Russian anchors; Easy appears only on graduated cards.
- **A hint counts as Hard.** A peek at the first letter can never buy a long interval.
- **Dictionary cards.** Tap any English word for its meanings and examples; the gold star adds exactly that sense to study.
- **Daily quotas and honest stats.** New-word quota in Discover and Add word, 30-day retention, 7/30-day forecast and stuck words in Statistics.
- **Offline everything.** Examples and the English–Russian translation model ship inside the APK; no account, no cloud.

## Build and install

Keep this directory next to VocabularyTrainer. Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, NDK r28c and the Rust aarch64-linux-android target. Set ANDROID_HOME and ANDROID_NDK_HOME for non-default installations. VT_BERGAMOT can point to the desktop Firefox English-to-Russian model directory. The offline examples and model are included in the APK.

Run `./build-apk.sh` and `adb install -r dist/VocabularyTrainerAndroid.apk`. Subsequent updates use the same private signing key under `~/.local/share/VocabularyTrainerAndroid/signing` (or XDG_DATA_HOME). Back up that directory securely to keep the update identity.

## Sync

On the home network, open Menu → Sync with computer. Startup, resuming the app, local changes and leaving a session also trigger sync. A new phone restores words, video lines, examples, settings, FSRS state and history from the common snapshot. Completed reviews are stored locally even without Wi-Fi. See the sibling project's SYNC.md for the exchange format.

## Testing on a phone

After building the native library, build `:app:assembleQaDebug` with Gradle. The QA app has a separate Android package and private database. Launch it with an explicit `--es testFolder vt-sync-test-…` pointing at a disposable folder. The QA variant rejects the production folder.

The bilingual example TSV files remain the editable source. During each build, `build.rs` runs `scripts/build-example-db.py` to generate a read-only indexed SQLite database embedded in the application. Word lookups use that database on both desktop and Android. The database is generated, not synced; selected card examples and review history remain in the user library and sync as before. Python 3 is required at build time.
