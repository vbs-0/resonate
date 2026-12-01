package com.resonate.speakercleaner;

import android.app.Activity;
import android.content.Context;
import android.content.res.ColorStateList;
import android.content.res.Configuration;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.Locale;

public final class MainActivity extends Activity implements CyclePlayer.Listener {
    private static final int[] DURATIONS = {15, 30, 60};
    private static final String[] FREQUENCIES = {"165 Hz", "280–720 Hz"};
    private final RadioButton[] modeButtons = new RadioButton[2];
    private final RadioButton[] durationButtons = new RadioButton[3];
    private int mode;
    private int durationIndex = 1;
    private int displayedSeconds = -1;

    private Palette palette;
    private CyclePlayer player;
    private TextView status;
    private TextView timer;
    private TextView frequency;
    private TextView note;
    private Button play;
    private Dial dial;

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        int nightMode = getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK;
        palette = new Palette(nightMode == Configuration.UI_MODE_NIGHT_YES);
        if (savedState != null) {
            int savedMode = savedState.getInt("mode");
            int savedDuration = savedState.getInt("duration", 1);
            if (savedMode >= 0 && savedMode < FREQUENCIES.length) mode = savedMode;
            if (savedDuration >= 0 && savedDuration < DURATIONS.length) durationIndex = savedDuration;
        }

        FrameLayout root = new FrameLayout(this);
        root.setBackgroundColor(palette.background);
        // Let the root view apply system insets as part of layout, once the window is ready.
        root.setFitsSystemWindows(true);
        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new FrameLayout.LayoutParams(-1, -1));
        FrameLayout content = new FrameLayout(this);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
        LinearLayout column = vertical();
        int maxWidth = getResources().getConfiguration().screenWidthDp > 550 ? dp(550) : -1;
        content.addView(column, new FrameLayout.LayoutParams(maxWidth, -1, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        column.setPadding(dp(18), dp(12), dp(18), dp(16));

        TextView brand = text("Resonate", 14, palette.accent, true);
        add(column, brand, 0);
        TextView title = text("Speaker Cleaner", 34, palette.text, true);
        title.setLetterSpacing(-0.045f);
        heading(title);
        add(column, title, 3);
        add(column, text("Play a tone through your phone’s speaker.", 14, palette.secondary, false), 5);
        // The player takes the viewport's extra height. The settings and tip keep their natural sizes.
        LinearLayout.LayoutParams playerLayout = new LinearLayout.LayoutParams(-1, -2, 1f);
        playerLayout.topMargin = dp(16);
        column.addView(createPlayerCard(), playerLayout);
        add(column, createSettingsCard(), 12);

        TextView tip = text("Disconnect headphones or Bluetooth audio and point the speaker grille down. The cycle starts at max media volume. Use the phone’s volume buttons to turn it down.", 13, palette.secondary, false);
        tip.setBackground(shape(palette.subtleSurface, palette.divider, 14));
        tip.setPadding(dp(13), dp(10), dp(13), dp(10));
        add(column, tip, 12);

        updateOptions();
        resetDisplay();
        setContentView(root);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
    }

    private LinearLayout createPlayerCard() {
        LinearLayout card = card();
        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Cleaning cycle", 16, palette.text, true);
        heading(title);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        status = text("", 12, palette.success, true);
        status.setPadding(dp(10), dp(5), dp(10), dp(5));
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        header.addView(status);
        add(card, header, 0);

        FrameLayout instrument = new FrameLayout(this);
        dial = new Dial(this, palette);
        instrument.addView(dial, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout dialContent = vertical();
        dialContent.setGravity(Gravity.CENTER);
        dialContent.setPadding(0, dp(26), 0, 0);
        timer = text("", 39, palette.text, true);
        timer.setTypeface(Typeface.create("sans-serif-condensed", Typeface.BOLD));
        timer.setGravity(Gravity.CENTER);
        dialContent.addView(timer);
        frequency = text("", 13, palette.accent, true);
        frequency.setGravity(Gravity.CENTER);
        dialContent.addView(frequency);
        instrument.addView(dialContent, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout.LayoutParams instrumentLayout = new LinearLayout.LayoutParams(-1, dp(192), 1f);
        instrumentLayout.topMargin = dp(10);
        card.addView(instrument, instrumentLayout);

        play = new Button(this);
        play.setAllCaps(false);
        play.setTextSize(16);
        play.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        play.setTextColor(palette.onPrimary);
        play.setText("Start cleaning");
        play.setBackground(ripple(shape(palette.accent, 0, 12)));
        play.setMinHeight(dp(48));
        play.setOnClickListener(view -> togglePlayback());
        add(card, play, 12);
        note = text("The cycle stops automatically.", 12, palette.secondary, false);
        note.setGravity(Gravity.CENTER);
        note.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        add(card, note, 8);
        return card;
    }

    private void togglePlayback() {
        if (player == null) {
            try {
                player = new CyclePlayer(this, this);
            } catch (RuntimeException | LinkageError error) {
                Log.e("Resonate", "Audio initialization failed", error);
                onStopped(false, "Couldn’t initialize audio. Tap Start cleaning to retry.");
                return;
            }
        }

        if (player.isBusy()) {
            player.stop();
        } else {
            showTime(DURATIONS[durationIndex], 0);
            player.start(mode, DURATIONS[durationIndex]);
        }
    }

    private LinearLayout createSettingsCard() {
        LinearLayout card = card();
        TextView title = text("Cycle settings", 16, palette.text, true);
        heading(title);
        add(card, title, 0);
        add(card, text("Cleaning mode", 13, palette.secondary, true), 11);
        RadioGroup modes = new RadioGroup(this);
        modes.setOrientation(RadioGroup.VERTICAL);
        modeButtons[0] = radio("Water eject", true);
        modeButtons[1] = radio("Dust sweep", true);
        for (RadioButton button : modeButtons) {
            RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(-1, -2);
            params.topMargin = dp(5);
            modes.addView(button, params);
        }
        modes.check(modeButtons[mode].getId());
        modes.setOnCheckedChangeListener((group, id) -> {
            mode = id == modeButtons[0].getId() ? 0 : 1;
            updateOptions();
            resetDisplay();
        });
        add(card, modes, 0);

        add(card, text("Duration", 13, palette.secondary, true), 12);
        RadioGroup durations = new RadioGroup(this);
        durations.setOrientation(RadioGroup.HORIZONTAL);
        for (int index = 0; index < DURATIONS.length; index++) {
            RadioButton button = radio(DURATIONS[index] + " sec", false);
            durationButtons[index] = button;
            RadioGroup.LayoutParams params = new RadioGroup.LayoutParams(0, -2, 1);
            if (index > 0) params.leftMargin = dp(5);
            durations.addView(button, params);
        }
        durations.check(durationButtons[durationIndex].getId());
        durations.setOnCheckedChangeListener((group, id) -> {
            for (int index = 0; index < durationButtons.length; index++) {
                if (durationButtons[index].getId() == id) durationIndex = index;
            }
            updateOptions();
            resetDisplay();
        });
        add(card, durations, 6);

        return card;
    }

    private void updateOptions() {
        for (RadioButton button : modeButtons) styleOption(button);
        for (RadioButton button : durationButtons) styleOption(button);
    }

    private void styleOption(RadioButton button) {
        boolean checked = button.isChecked();
        button.setBackground(ripple(shape(checked ? palette.subtleSurface : palette.surface, checked ? palette.accent : palette.controlBorder, 9)));
        button.setTextColor(checked ? palette.accent : palette.text);
    }

    private RadioButton radio(String label, boolean circle) {
        RadioButton button = new RadioButton(this);
        button.setId(View.generateViewId());
        button.setText(label);
        button.setTextSize(14);
        button.setMinHeight(dp(44));
        button.setPadding(dp(8), 0, dp(8), 0);
        if (circle) {
            button.setButtonTintList(new ColorStateList(
                    new int[][] {{android.R.attr.state_checked}, {}},
                    new int[] {palette.accent, palette.secondary}));
        } else {
            button.setButtonDrawable(0);
        }
        button.setGravity(circle ? Gravity.CENTER_VERTICAL : Gravity.CENTER);
        return button;
    }

    private void resetDisplay() {
        showTime(DURATIONS[durationIndex], 0);
        frequency.setText(FREQUENCIES[mode]);
        setStatus("Ready", palette.success, palette.successSurface);
        play.setText("Start cleaning");
        note.setText("The cycle stops automatically.");
    }

    private void setStatus(String label, int tint, int background) {
        status.setText(label);
        status.setTextColor(tint);
        status.setBackground(shape(background, 0, 20));
    }

    private void showTime(int seconds, float progress) {
        if (displayedSeconds != seconds) {
            displayedSeconds = seconds;
            timer.setText(String.format(Locale.ROOT, "%02d:%02d", seconds / 60, seconds % 60));
            timer.setContentDescription(seconds + " seconds remaining");
        }
        dial.setProgress(progress);
    }

    private void setPlayingControls(boolean playing) {
        for (RadioButton button : modeButtons) button.setEnabled(!playing);
        for (RadioButton button : durationButtons) button.setEnabled(!playing);
        if (playing) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            play.setText("Stop cleaning");
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        }
    }

    @Override public void onPreparing() {
        setPlayingControls(true);
        setStatus("Preparing", palette.accent, palette.subtleSurface);
        note.setText("Getting the tone ready…");
    }

    @Override public void onPlaying() {
        setStatus("Playing", palette.accent, palette.subtleSurface);
        note.setText("The cycle stops automatically.");
    }

    @Override public void onProgress(long remainingMillis, float progress) {
        showTime((int) ((remainingMillis + 999) / 1000), progress);
    }

    @Override public void onStopped(boolean completed, String message) {
        setPlayingControls(false);
        resetDisplay();
        if (completed) {
            showTime(0, 1);
            setStatus("Complete", palette.success, palette.successSurface);
            play.setText("Start again");
            note.setText("Cleaning cycle finished.");
        } else if (message != null) {
            setStatus("Stopped", palette.accent, palette.subtleSurface);
            note.setText(message);
        }
    }

    @Override protected void onPause() {
        if (player != null) player.stop();
        super.onPause();
    }

    @Override protected void onDestroy() {
        if (player != null) player.close();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt("mode", mode);
        state.putInt("duration", durationIndex);
        super.onSaveInstanceState(state);
    }

    private LinearLayout card() {
        LinearLayout card = vertical();
        card.setPadding(dp(14), dp(12), dp(14), dp(12));
        card.setBackground(shape(palette.surface, palette.divider, 18));
        return card;
    }

    private LinearLayout vertical() {
        LinearLayout result = new LinearLayout(this);
        result.setOrientation(LinearLayout.VERTICAL);
        return result;
    }

    private void add(LinearLayout container, View child, int marginTop) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.topMargin = dp(marginTop);
        container.addView(child, params);
    }

    private TextView text(String text, int size, int color, boolean bold) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        if (bold) label.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        return label;
    }

    private void heading(TextView view) {
        if (Build.VERSION.SDK_INT >= 28) view.setAccessibilityHeading(true);
    }

    private RippleDrawable ripple(GradientDrawable background) {
        return new RippleDrawable(ColorStateList.valueOf(palette.ripple), background, null);
    }

    private GradientDrawable shape(int fill, int border, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill);
        shape.setCornerRadius(dp(radius));
        if (border != 0) shape.setStroke(dp(1), border);
        return shape;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private static final class Palette {
        final int background;
        final int surface;
        final int subtleSurface;
        final int text;
        final int secondary;
        final int accent;
        final int onPrimary;
        final int divider;
        final int controlBorder;
        final int success;
        final int successSurface;
        final int ripple;

        Palette(boolean dark) {
            background = dark ? 0xff111418 : 0xfff1f3f5;
            surface = dark ? 0xff1c2127 : 0xffffffff;
            subtleSurface = dark ? 0xff282f38 : 0xffe8edf2;
            text = dark ? 0xfff5f7fa : 0xff17212b;
            secondary = dark ? 0xffbac4d0 : 0xff4b5563;
            accent = dark ? 0xffffad92 : 0xffa63718;
            onPrimary = dark ? 0xff2a110a : 0xffffffff;
            divider = dark ? 0xff37414c : 0xffd4dce5;
            controlBorder = dark ? 0xff738194 : 0xff778596;
            success = dark ? 0xffa1e4ba : 0xff25583f;
            successSurface = dark ? 0xff24382f : 0xffe0f0e7;
            ripple = dark ? 0x22ffffff : 0x220d2338;
        }
    }

    private static final class Dial extends View {
        private static final int[] WAVE = {5, 10, 17, 12, 22, 12, 17, 10, 5};
        private static final float[] TICKS = createTicks();
        private final Palette palette;
        private final float maxSize;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private float progress;

        Dial(Context context, Palette palette) {
            super(context);
            this.palette = palette;
            maxSize = 280 * getResources().getDisplayMetrics().density;
            setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        void setProgress(float value) {
            if (progress != value) {
                progress = value;
                invalidate();
            }
        }

        private static float[] createTicks() {
            int count = 48;
            float[] lines = new float[count * 4];
            for (int tick = 0; tick < count; tick++) {
                double angle = 2 * Math.PI * tick / count;
                float x = (float) Math.sin(angle);
                float y = -(float) Math.cos(angle);
                int at = tick * 4;
                lines[at] = 96 + 95 * x;
                lines[at + 1] = 96 + 95 * y;
                lines[at + 2] = 96 + 91 * x;
                lines[at + 3] = 96 + 91 * y;
            }
            return lines;
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float size = Math.min(maxSize, Math.min(getWidth(), getHeight()));
            canvas.save();
            canvas.translate((getWidth() - size) / 2, (getHeight() - size) / 2);
            canvas.scale(size / 192f, size / 192f);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(palette.subtleSurface);
            canvas.drawCircle(96, 96, 73, paint);

            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.BUTT);
            paint.setColor(palette.controlBorder);
            paint.setStrokeWidth(1.6f);
            canvas.drawCircle(96, 96, 82, paint);
            canvas.drawLines(TICKS, paint);

            paint.setColor(palette.accent);
            paint.setStrokeWidth(2.4f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            canvas.drawArc(14, 14, 178, 178, -90, 360 * progress, false, paint);
            canvas.save();
            canvas.rotate(360 * progress, 96, 96);
            paint.setStyle(Paint.Style.FILL);
            canvas.drawCircle(96, 14, 3.4f, paint);
            canvas.restore();
            for (int index = 0; index < WAVE.length; index++) {
                float x = 76 + index * 5;
                float halfHeight = WAVE[index] / 2f;
                canvas.drawLine(x, 60 - halfHeight, x, 60 + halfHeight, paint);
            }
            canvas.restore();
        }
    }
}
