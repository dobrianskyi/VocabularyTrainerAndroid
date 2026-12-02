// Compile the desktop presentation and learning engine from their single source.
include!("../../VocabularyTrainer/src/main.rs");
mod mobile;

#[unsafe(no_mangle)]
fn android_main(activity: android_activity::AndroidApp) {
    if let Err(error) = mobile::initialize(&activity).and_then(|_| run_app(activity)) {
        eprintln!("VocabularyTrainer startup: {error:#}");
        mobile::report(&format!("{error:#}"));
    }
    mobile::release();
}
