package io.freemytv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.TextView;

/**
 * The Free My TV home screen (Android's "Home" role in Free My TV mode). It runs in the :home process: if it crashes,
 * the safety net in the main process keeps working. On the 3rd crash within 5 min, the Watchdog gives the home screen
 * back to the TV's original one.
 */
public class HomeActivity extends Activity {
    private HomeView home;
    private int prefsVersion = Prefs.version;   // settings changed while we were away: start over
    private static HomeActivity shown;   // on screen: in front, or behind the settings drawer

    /** Settings > Theme is open over the home screen: it comes alive behind the drawer. */
    static void showBehind() {
        if (shown != null && shown.home != null) shown.home.resumeBehind();
    }

    /** Another page of the settings: the home screen stays as it is behind the drawer. */
    static void stillBehind() {
        if (shown != null && shown.home != null) shown.home.setStill(true);
    }

    /** The settings' own screensaver covers the home screen: no need to draw both. */
    static void hideBehind() {
        if (shown != null && shown.home != null) shown.home.pause();
    }

    /** The look changed (Prefs, from version `before`): shown right away, instead of starting over on the way back. */
    static void restyle(int before) {
        if (shown == null || shown.home == null || before == Prefs.version) return;
        if (shown.prefsVersion == before) shown.prefsVersion = Prefs.version;
        shown.home.restyle();
    }

    /** A new picture of the home screen for the drawer's glass; `done` runs once it is there. */
    static void shoot(Runnable done) {
        if (shown != null && shown.home != null) shown.home.shoot(done);
    }

    @Override protected void onStart() {
        super.onStart();
        shown = this;
    }

    @Override protected void onStop() {
        if (shown == this) shown = null;
        if (home != null) home.pause();
        super.onStop();
    }

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Watchdog.install(this);
        if (Watchdog.crashedTooOften(this)) {
            // Don't try to draw again: only show a notice while the main process restores the original home screen.
            HomeMode.requestRevertHome(this);
            TextView t = new TextView(this);
            t.setText(Ui.tr("O Início do Weatherglass TV teve um problema.\nVoltando para o Início original da TV…",
                    "Weatherglass TV's home screen ran into a problem.\nGoing back to the TV's original home screen…"));
            t.setTextColor(Color.WHITE);
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 22);
            t.setGravity(Gravity.CENTER);
            t.setBackgroundColor(Color.rgb(7, 11, 30));
            setContentView(t);
            return;
        }
        Ui.init(this);
        home = new HomeView(this);
        setContentView(home);
        getWindow().setBackgroundDrawable(null);
        // The control page on the home network (Settings → About shows its address and code)
        Dashboard.start(this, new Dashboard.Host() {
            @Override public void openInputs() { if (home != null) home.showInputs(); }
            @Override public void openCamera() { if (home != null) home.showCamera(); }
            @Override public boolean hasCamera() { return home != null && home.hasCamera(); }
        });
    }

    @Override protected void onResume() {
        super.onResume();
        if (prefsVersion != Prefs.version) {
            prefsVersion = Prefs.version;
            HomeData.get(this).settingsChanged();
            recreate();   // a new language or city: draw everything again
            return;
        }
        if (home != null) home.resume();
    }

    @Override protected void onPause() {
        if (home != null && !home.staysBehind()) home.pause();
        super.onPause();
    }

    /** Home button pressed on the home screen: back to the entry state (focus on the first app, sheet closed). */
    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        if (home != null) home.reset(true);
    }

    @Override protected void onDestroy() {
        Dashboard.stop(this);
        if (home != null) home.destroy();
        super.onDestroy();
    }

    @Override public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        if (level >= TRIM_MEMORY_COMPLETE) {
            Recs.get(this).trim();
            if (home != null) home.trim();
        }
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        if (RemoteKeys.onKey(this, event)) return true;
        if (home != null && home.onKey(event)) return true;
        return super.dispatchKeyEvent(event);
    }

}
