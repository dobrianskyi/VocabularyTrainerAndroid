use android_activity::AndroidApp;
use anyhow::{Context, Result, anyhow, ensure};
use jni::{
    JNIEnv, JavaVM,
    objects::{GlobalRef, JByteArray, JObject, JString, JValue},
};
use std::{
    path::PathBuf,
    sync::{OnceLock, RwLock},
};

static ACTIVITY: RwLock<Option<(JavaVM, GlobalRef)>> = RwLock::new(None);
static FILES: OnceLock<PathBuf> = OnceLock::new();

pub fn initialize(app: &AndroidApp) -> Result<()> {
    // Both handles belong to AndroidApp. Keep a separate global reference for workers.
    let vm = unsafe { JavaVM::from_raw(app.vm_as_ptr().cast()) }?;
    let reference = {
        let env = vm.attach_current_thread()?;
        let activity = unsafe { JObject::from_raw(app.activity_as_ptr().cast()) };
        env.new_global_ref(activity)?
    };
    *ACTIVITY.write().unwrap() = Some((vm, reference));
    let dir: String = call(|env, obj| {
        let value = env
            .call_method(obj, "prepareFiles", "()Ljava/lang/String;", &[])?
            .l()?;
        Ok(env.get_string(&JString::from(value))?.into())
    })?;
    let _ = FILES.set(PathBuf::from(dir));
    Ok(())
}

pub fn release() {
    ACTIVITY.write().unwrap().take();
}
pub fn root() -> Result<PathBuf> {
    FILES
        .get()
        .cloned()
        .context("Missing Android files directory")
}

fn call<T>(f: impl FnOnce(&mut JNIEnv, &JObject) -> Result<T>) -> Result<T> {
    let guard = ACTIVITY.read().unwrap();
    let (vm, activity) = guard.as_ref().context("Activity closed")?;
    let mut env = vm.attach_current_thread()?;
    let result = f(&mut env, activity.as_obj());
    if env.exception_check()? {
        let thrown = env.exception_occurred()?;
        env.exception_clear()?;
        let text = env
            .call_method(thrown, "toString", "()Ljava/lang/String;", &[])?
            .l()?;
        let text: String = env.get_string(&text.into())?.into();
        return Err(anyhow!(text));
    }
    result
}

/// A light haptic tap (0 = answer shown, 1 = grade); errors are ignored.
pub fn haptic(kind: i32) {
    let _ = call(|env, activity| {
        env.call_method(activity, "haptic", "(I)V", &[jni::objects::JValue::Int(kind)])?;
        Ok(())
    });
}
pub fn report(message: &str) {
    let _ = call(|env, activity| {
        let text = env.new_string(message)?;
        env.call_method(
            activity,
            "reportStartup",
            "(Ljava/lang/String;)V",
            &[(&text).into()],
        )?;
        Ok(())
    });
}
pub fn folder() -> Result<String> {
    call(|env, activity| {
        let value = env
            .call_method(activity, "syncFolder", "()Ljava/lang/String;", &[])?
            .l()?;
        Ok(env.get_string(&value.into())?.into())
    })
}
pub fn read(folder: &str) -> Result<Option<Vec<u8>>> {
    call(|env, activity| {
        let folder = env.new_string(folder)?;
        let bytes = env
            .call_method(
                activity,
                "readSnapshot",
                "(Ljava/lang/String;)[B",
                &[(&folder).into()],
            )?
            .l()?;
        if bytes.is_null() {
            return Ok(None);
        }
        Ok(Some(env.convert_byte_array(JByteArray::from(bytes))?))
    })
}
pub fn publish(folder: &str, bytes: &[u8]) -> Result<bool> {
    call(|env, activity| {
        let folder = env.new_string(folder)?;
        let bytes = env.byte_array_from_slice(bytes)?;
        Ok(env
            .call_method(
                activity,
                "publishSnapshot",
                "(Ljava/lang/String;[B)Z",
                &[(&folder).into(), (&bytes).into()],
            )?
            .z()?)
    })
}
pub fn translate(sentences: &[String]) -> Result<Vec<String>> {
    call(|env, activity| {
        let request = env.new_string(serde_json::to_string(sentences)?)?;
        let response = env
            .call_method(
                activity,
                "translate",
                "(Ljava/lang/String;)Ljava/lang/String;",
                &[JValue::Object(&request)],
            )?
            .l()?;
        let json: String = env.get_string(&response.into())?.into();
        let lines: Vec<String> = serde_json::from_str(&json)?;
        ensure!(
            lines.len() == sentences.len() && lines.iter().all(|s| !s.trim().is_empty()),
            "Incomplete translation"
        );
        Ok(lines)
    })
}

pub fn margins(scale: f32) -> eframe::egui::Margin {
    let mut values = [0; 4];
    let _ = call(|env, activity| {
        let array = env.call_method(activity, "safeInsets", "()[I", &[])?.l()?;
        env.get_int_array_region(jni::objects::JIntArray::from(array), 0, &mut values)?;
        Ok(())
    });
    let [left, right, top, bottom] =
        values.map(|px| ((px as f32 / scale).ceil() as i32 + 12).clamp(0, 127) as i8);
    eframe::egui::Margin {
        left,
        right,
        top,
        bottom,
    }
}

static EDITED: std::sync::Mutex<Option<(String, String)>> = std::sync::Mutex::new(None);
#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dobrianskyi_vocabularytrainer_TrainerActivity_finishEdit(
    mut env: JNIEnv,
    _: jni::objects::JClass,
    key: JString,
    text: JString,
) {
    if let (Ok(key), Ok(text)) = (env.get_string(&key), env.get_string(&text)) {
        *EDITED.lock().unwrap() = Some((key.into(), text.into()));
    }
}

pub fn edit_field(
    ui: &mut eframe::egui::Ui,
    label: &str,
    text: &mut String,
    multi: bool,
) -> eframe::egui::Response {
    let shown: &str = if text.is_empty() { label } else { text };
    let response = ui.add_sized(
        [ui.available_width(), 46.],
        eframe::egui::Button::new(shown).wrap(),
    );
    edit_dialog(ui, label, text, multi, None, response)
}

pub fn number_field(
    ui: &mut eframe::egui::Ui,
    label: &str,
    value: &mut u32,
    range: std::ops::RangeInclusive<u32>,
) {
    let mut text = value.to_string();
    let response = ui.add_sized([72., 44.], eframe::egui::Button::new(&text));
    if edit_dialog(ui, label, &mut text, false, Some(&range), response).changed()
        && let Ok(n) = text.parse::<u32>()
        && range.contains(&n)
    {
        *value = n;
    }
}

fn edit_dialog(
    ui: &eframe::egui::Ui,
    label: &str,
    text: &mut String,
    multi: bool,
    range: Option<&std::ops::RangeInclusive<u32>>,
    mut response: eframe::egui::Response,
) -> eframe::egui::Response {
    let key = format!("{:?}", ui.scope_id().with(label));
    if response.clicked() {
        let _ = call(|env, activity| {
            let key = env.new_string(&key)?;
            let label = env.new_string(label)?;
            let text = env.new_string(text.as_str())?;
            env.call_method(
                activity,
                "editField",
                "(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;ZII)V",
                &[
                    (&key).into(),
                    (&label).into(),
                    (&text).into(),
                    JValue::Bool(multi.into()),
                    JValue::Int(range.map_or(-1, |r| *r.start() as i32)),
                    JValue::Int(range.map_or(-1, |r| *r.end() as i32)),
                ],
            )?;
            Ok(())
        });
    }
    let mut edited = EDITED.lock().unwrap();
    if edited.as_ref().is_some_and(|(id, _)| id == &key) {
        *text = edited.take().unwrap().1;
        response.mark_changed();
    }
    response
}

use std::sync::atomic::{AtomicBool, Ordering};
static RESUMED: AtomicBool = AtomicBool::new(false);
static BACKGROUND_SYNC: AtomicBool = AtomicBool::new(false);
pub fn resumed() -> bool {
    RESUMED.swap(false, Ordering::AcqRel)
}

#[unsafe(no_mangle)]
pub extern "system" fn Java_io_github_dobrianskyi_vocabularytrainer_TrainerActivity_changedVisibility(
    _: JNIEnv,
    _: jni::objects::JClass,
    visible: jni::sys::jboolean,
) {
    if visible != 0 {
        RESUMED.store(true, Ordering::Release);
    } else if let Ok(root) = root()
        && !BACKGROUND_SYNC.swap(true, Ordering::AcqRel)
    {
        std::thread::spawn(move || {
            let result = folder()
                .and_then(|folder| crate::sync::run(&root.join("VocabularyTrainer"), &folder, false));
            if let Err(e) = result {
                eprintln!("Background sync pending: {e:#}");
            }
            BACKGROUND_SYNC.store(false, Ordering::Release);
            RESUMED.store(true, Ordering::Release);
        });
    }
}

static TRANSLATIONS: OnceLock<std::sync::mpsc::Sender<()>> = OnceLock::new();
static TRANSLATION_ERROR: std::sync::Mutex<Option<String>> = std::sync::Mutex::new(None);
pub fn translation_error() -> Option<String> {
    TRANSLATION_ERROR.lock().unwrap().take()
}

pub fn schedule_translation() -> Result<()> {
    TRANSLATIONS
        .get_or_init(|| {
            let (sender, receiver) = std::sync::mpsc::channel();
            std::thread::spawn(move || {
                while receiver.recv().is_ok() {
                    while receiver.try_recv().is_ok() {}
                    match fill_translations() {
                        Ok(true) => RESUMED.store(true, Ordering::Release),
                        Ok(false) => {}
                        Err(e) => {
                            *TRANSLATION_ERROR.lock().unwrap() =
                                Some(format!("Translation pending · {e:#}"))
                        }
                    }
                }
            });
            sender
        })
        .send(())
        .context("Translation worker stopped")
}

fn fill_translations() -> Result<bool> {
    let mut db = rusqlite::Connection::open(root()?.join("VocabularyTrainer/trainer.sqlite3"))?;
    db.busy_timeout(std::time::Duration::from_secs(3))?;
    let lines = db.prepare("SELECT en FROM dictionary_entries WHERE en<>'' AND ru='' UNION SELECT sentence FROM contexts WHERE sentence<>'' AND sentence NOT IN (SELECT sentence FROM video_translations)")?
        .query_map([], |row| row.get(0))?.collect::<rusqlite::Result<Vec<String>>>()?;
    if lines.is_empty() {
        return Ok(false);
    }
    for chunk in lines.chunks(32) {
        let translated = translate(chunk)?;
        let tx = db.transaction()?;
        for (en, ru) in chunk.iter().zip(translated) {
            tx.execute(
                "UPDATE dictionary_entries SET ru=? WHERE en=? AND ru=''",
                rusqlite::params![ru.trim(), en],
            )?;
            tx.execute("INSERT OR IGNORE INTO video_translations(sentence,ru) SELECT ?,? WHERE EXISTS(SELECT 1 FROM contexts WHERE sentence=?)", rusqlite::params![en, ru.trim(), en])?;
        }
        tx.commit()?;
    }
    Ok(true)
}
