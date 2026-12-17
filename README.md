# VocabularyTrainerAndroid

ARM64 Android client for VocabularyTrainer. The two sibling projects compile the same Rust interface, SQLite schema, scheduler, grammar corpus, lexicon and sync merge code. Word definitions open on tap. Android uses its own private SQLite database and connects to the household SMB share over Wi-Fi. Imports from RivPlayer take place on the computer.

![Menu with sync](docs/screenshots/menu-sync.jpg)

## Studying

![Dictionary card on tap](docs/screenshots/tap-try.jpg)

- **Same Anki-compatible FSRS-6 engine as the desktop.** Short intraday steps drill fresh and missed words the same day; graduated cards spread with deterministic fuzz. All four Anki grades are always available and preview their intervals.
- **Dictionary cards.** Tap any English word for its meanings and examples; the gold star adds exactly that sense to study.
- **20,000 words in Oxford order.** The word list follows the Oxford 3000/5000 levels (A1 → C1, then rarer words); every entry has examples. Discover, statistics and the word list group words by level: A1, A2, B1, B2, C1 and C2 in parts. Update the desktop app together with this one: older versions cannot sync ranks above 11,000.
- **Words in many tenses.** A word card shows the word in a different tense at every review (past, now, Present Perfect, will, going to…), with a one-line reason, and brings negatives and questions regularly (about 60 / 20 / 20); tapping the tense name opens a full explanation. **Study first** puts a word at the front of the new-card queue.
- **Phrasal verbs, synonyms, hesitation.** About 480 phrasal verbs by level; synonym hints on Russian-to-English cards; long thinking before Good counts as Hard; swipe left/right to grade; daily goal, streak and text size.
- **Dictionary page.** Menu → Library → Dictionary looks up an English word (went → go) or a Russian one in any form (собаки → dog) with pronunciation, verb forms and examples.
- **Daily quotas and Anki-style stats.** Review and new-card limits, True Retention, future due, card states and leeches in Statistics.
- **Offline everything.** Examples and the English–Russian translation model ship inside the APK; no account, no cloud.

## Build and install

Keep this directory next to VocabularyTrainer. Use JDK 17, Android SDK Platform 35, Build Tools 35.0.0, NDK r28c and the Rust aarch64-linux-android target. Set ANDROID_HOME and ANDROID_NDK_HOME for non-default installations. VT_BERGAMOT can point to the desktop Firefox English-to-Russian model directory. The offline examples and model are included in the APK.

Run `./build-apk.sh` and `adb install -r dist/VocabularyTrainerAndroid.apk`. Subsequent updates use the same private signing key under `~/.local/share/VocabularyTrainerAndroid/signing` (or XDG_DATA_HOME). Back up that directory securely to keep the update identity.

## Sync

On the home network, open Menu → Sync with computer. Startup, resuming the app, local changes and leaving a session also trigger sync. A new phone restores words, video lines, examples, settings, FSRS state and history from the common snapshot. Completed reviews are stored locally even without Wi-Fi. See the sibling project's SYNC.md for the exchange format.

## Testing on a phone

After building the native library, build `:app:assembleQaDebug` with Gradle. The QA app has a separate Android package and private database. Launch it with an explicit `--es testFolder vt-sync-test-…` pointing at a disposable folder. The QA variant rejects the production folder.

The bilingual example TSV files remain the editable source. During each build, `build.rs` runs `scripts/build-example-db.py` to generate a read-only indexed SQLite database embedded in the application. Word lookups use that database on both desktop and Android. The database is generated, not synced; selected card examples and review history remain in the user library and sync as before. Python 3 is required at build time.
