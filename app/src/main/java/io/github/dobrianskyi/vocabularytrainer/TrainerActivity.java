package io.github.dobrianskyi.vocabularytrainer;

import android.app.AlertDialog;
import android.util.Log;
import com.google.androidgamesdk.GameActivity;
import java.io.File;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;

public final class TrainerActivity extends GameActivity {
    static { System.loadLibrary("vocabulary_trainer"); }

    private volatile int topInset, bottomInset, leftInset, rightInset;

    @Override protected void onSetUpWindow() {
        super.onSetUpWindow();
        android.view.Window window = getWindow();
        if (android.os.Build.VERSION.SDK_INT >= 28) {
            android.view.WindowManager.LayoutParams lp = window.getAttributes();
            lp.layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            window.setAttributes(lp);
        }
        window.getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | android.view.View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | android.view.View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
        window.setStatusBarColor(0xff181818);
        window.setNavigationBarColor(0xff181818);
        window.getDecorView().getViewTreeObserver().addOnGlobalLayoutListener(() -> {
            android.view.WindowInsets i = window.getDecorView().getRootWindowInsets();
            if (i == null) return;
            topInset = i.getStableInsetTop();
            bottomInset = i.getStableInsetBottom();
            leftInset = i.getStableInsetLeft();
            rightInset = i.getStableInsetRight();
            if (android.os.Build.VERSION.SDK_INT >= 28 && i.getDisplayCutout() != null) {
                topInset = Math.max(topInset, i.getDisplayCutout().getSafeInsetTop());
                leftInset = Math.max(leftInset, i.getDisplayCutout().getSafeInsetLeft());
                rightInset = Math.max(rightInset, i.getDisplayCutout().getSafeInsetRight());
                bottomInset = Math.max(bottomInset, i.getDisplayCutout().getSafeInsetBottom());
            }
        });
    }
    public int[] safeInsets() { return new int[]{leftInset, rightInset, topInset, bottomInset}; }

    private static native void finishEdit(String key, String text);
    public void editField(String key, String label, String text, boolean multiline, int min, int max) {
        runOnUiThread(() -> {
            android.widget.EditText editor = new android.widget.EditText(this);
            editor.setSingleLine(!multiline);
            boolean numeric = min >= 0;
            if (numeric) {
                editor.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
                editor.setImeOptions(android.view.inputmethod.EditorInfo.IME_ACTION_DONE);
            }
            editor.setText(text);
            if (numeric) editor.selectAll(); else editor.setSelection(text.length());
            android.widget.FrameLayout frame = new android.widget.FrameLayout(this);
            int margin = Math.round(20 * getResources().getDisplayMetrics().density);
            frame.setPadding(margin, 0, margin, 0);
            frame.addView(editor);
            AlertDialog dialog = new AlertDialog.Builder(this).setTitle(label).setView(frame)
                    .setPositiveButton("Done", null)
                    .setNegativeButton("Cancel", null).create();
            editor.requestFocus();
            dialog.setOnShowListener(d -> {
                editor.requestFocus();
                Runnable save = () -> {
                    String input = editor.getText().toString();
                    if (numeric) {
                        int value;
                        try { value = Integer.parseInt(input); }
                        catch (NumberFormatException error) { value = -1; }
                        if (value < min || value > max) {
                            editor.setError("Enter a number from " + min + " to " + max);
                            return;
                        }
                    }
                    finishEdit(key, input);
                    dialog.dismiss();
                };
                dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> save.run());
                if (numeric) {
                    editor.selectAll();
                    editor.setOnEditorActionListener((v, action, event) -> {
                        if (action != android.view.inputmethod.EditorInfo.IME_ACTION_DONE) return false;
                        save.run();
                        return true;
                    });
                }
                ((android.view.inputmethod.InputMethodManager)getSystemService(INPUT_METHOD_SERVICE))
                        .showSoftInput(editor, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT);
            });
            dialog.getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE);
            dialog.show();
        });
    }
    public String prepareFiles() throws Exception {
        File dir = new File(getFilesDir(), "assets");
        Files.createDirectories(dir.toPath());
        long version = getPackageManager().getPackageInfo(getPackageName(), 0).lastUpdateTime;
        File stamp = new File(dir, "examples.version");
        File db = new File(dir, "examples.sqlite3");
        if (!db.isFile() || !stamp.isFile() || stamp.lastModified() != version) {
            File tmp = File.createTempFile("examples-", ".tmp", dir);
            try (InputStream asset = getAssets().open("examples.sqlite3")) {
                Files.copy(asset, tmp.toPath(), StandardCopyOption.REPLACE_EXISTING);
                Files.move(tmp.toPath(), db.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
                stamp.createNewFile();
                stamp.setLastModified(version);
            } finally { tmp.delete(); }
        }
        return getFilesDir().getAbsolutePath();
    }

    private static native void changedVisibility(boolean visible);
    @Override protected void onResume() { super.onResume(); changedVisibility(true); }
    @Override protected void onStop() { changedVisibility(false); super.onStop(); }

    public String syncFolder() {
        if (getPackageName().endsWith(".qa")) {
            String folder = getIntent().getStringExtra("testFolder");
            if (folder == null || !folder.matches("vt-sync-test-[a-zA-Z0-9-]+"))
                throw new IllegalStateException("Start the QA app with a private testFolder");
            return folder;
        }
        return "VocabularyTrainer";
    }
    public byte[] readSnapshot(String folder) throws Exception {
        return LibraryShare.read(folder);
    }
    public boolean publishSnapshot(String folder, byte[] bytes) throws Exception {
        return LibraryShare.publish(folder, bytes);
    }
    public String translate(String lines) throws Exception {
        return LocalTranslator.translate(this, lines);
    }
    public void reportStartup(String message) {
        Log.e("VocabularyTrainer", message);
        runOnUiThread(() -> new AlertDialog.Builder(this).setTitle("VocabularyTrainer")
                .setMessage(message).setPositiveButton("Close", (d, w) -> finish()).show());
    }
}
