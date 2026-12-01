package com.resonate.speakercleaner;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRouting;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

final class CyclePlayer {
    interface Listener {
        void onPreparing();
        void onPlaying();
        void onProgress(long remainingMillis, float progress);
        void onStopped(boolean completed, String message);
    }

    private static final AudioAttributes ATTRIBUTES = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build();

    private final AudioManager audio;
    private final Listener listener;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService synthesis = Executors.newSingleThreadExecutor();
    private final AudioManager.OnAudioFocusChangeListener focusListener = change -> {
        if (change < 0 && this.busy) finish(false, "Playback interrupted.");
    };
    private final AudioRouting.OnRoutingChangedListener routingListener = routing -> checkRoute();
    private final Runnable tick = this::tick;

    private AudioTrack track;
    private AudioFocusRequest focusRequest;
    private boolean focusHeld;
    private boolean busy;
    private long sequence;
    private long routeDeadline;
    private long startedAt;
    private long duration;
    private int previousMediaVolume = -1;
    private int boostedMediaVolume;
    // Only the synthesis thread accesses the cached PCM.
    private int cachedMode = -1;
    private short[] cachedSamples;

    CyclePlayer(Context context, Listener listener) {
        audio = context.getSystemService(AudioManager.class);
        this.listener = listener;
    }

    boolean isBusy() {
        return busy;
    }

    void start(int mode, int seconds) {
        if (busy) return;
        busy = true;
        duration = seconds * 1000L;
        long request = ++sequence;
        listener.onPreparing();

        synthesis.execute(() -> {
            try {
                if (mode != cachedMode) {
                    short[] samples = ToneEngine.render(mode);
                    if (samples == null || samples.length == 0) {
                        throw new IllegalStateException("Rust engine returned no audio");
                    }
                    cachedSamples = samples;
                    cachedMode = mode;
                }
                short[] samples = cachedSamples;
                int sampleRate = ToneEngine.sampleRate();
                main.post(() -> {
                    if (sequence == request) play(samples, sampleRate);
                });
            } catch (RuntimeException | LinkageError error) {
                Log.e("Resonate", "Tone synthesis failed", error);
                main.post(() -> {
                    if (sequence == request) finish(false, "The tone couldn’t be generated.");
                });
            }
        });
    }

    void stop() {
        if (busy) finish(false, null);
    }

    void close() {
        stop();
        synthesis.shutdownNow();
    }

    private void play(short[] samples, int sampleRate) {
        try {
            if (!requestFocus()) {
                finish(false, "Couldn’t get audio focus. Try again.");
                return;
            }
            AudioFormat format = new AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .setSampleRate(sampleRate)
                    .build();
            track = new AudioTrack.Builder()
                    .setAudioAttributes(ATTRIBUTES)
                    .setAudioFormat(format)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples.length * Short.BYTES)
                    .build();
            if (track.getState() == AudioTrack.STATE_UNINITIALIZED
                    || track.write(samples, 0, samples.length) != samples.length
                    || track.setLoopPoints(0, samples.length, -1) != AudioTrack.SUCCESS) {
                throw new IllegalStateException("AudioTrack could not load the PCM loop");
            }

            for (AudioDeviceInfo device : audio.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
                if (isSpeaker(device) && track.setPreferredDevice(device)) break;
            }
            // Let Android resolve the route before making the tone audible.
            track.setVolume(0);
            track.addOnRoutingChangedListener(routingListener, main);
            routeDeadline = SystemClock.elapsedRealtime() + 1500;
            track.play();
            tick();
        } catch (RuntimeException error) {
            Log.e("Resonate", "Playback failed", error);
            finish(false, "Couldn’t start speaker playback.");
        }
    }

    private boolean requestFocus() {
        int result;
        if (Build.VERSION.SDK_INT >= 26) {
            focusRequest = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(ATTRIBUTES)
                    .setWillPauseWhenDucked(true)
                    .setOnAudioFocusChangeListener(focusListener, main)
                    .build();
            result = audio.requestAudioFocus(focusRequest);
        } else {
            result = audio.requestAudioFocus(focusListener, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        }
        focusHeld = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        return focusHeld;
    }

    private static boolean isSpeaker(AudioDeviceInfo device) {
        return device != null && (device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER
                || device.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER_SAFE);
    }

    private void boostMediaVolume() {
        int stream = AudioManager.STREAM_MUSIC;
        try {
            if (audio.isVolumeFixed()) return;
            int current = audio.getStreamVolume(stream);
            int maximum = audio.getStreamMaxVolume(stream);
            if (current < maximum) {
                audio.setStreamVolume(stream, maximum, 0);
                previousMediaVolume = current;
                boostedMediaVolume = maximum;
            }
        } catch (RuntimeException error) {
            Log.w("Resonate", "Couldn’t raise media volume", error);
        }
    }

    private void restoreMediaVolume() {
        int previous = previousMediaVolume;
        previousMediaVolume = -1;
        if (previous < 0) return;

        int stream = AudioManager.STREAM_MUSIC;
        try {
            // Keep any volume adjustment made during the cycle.
            if (audio.getStreamVolume(stream) == boostedMediaVolume) {
                audio.setStreamVolume(stream, previous, 0);
            }
        } catch (RuntimeException error) {
            Log.w("Resonate", "Couldn’t restore media volume", error);
        }
    }

    private void checkRoute() {
        if (track == null) return;
        if (isSpeaker(track.getRoutedDevice())) {
            if (startedAt == 0) {
                boostMediaVolume();
                startedAt = SystemClock.elapsedRealtime();
                track.setVolume(1.0f);
                listener.onPlaying();
            }
        } else if (startedAt != 0 || SystemClock.elapsedRealtime() >= routeDeadline) {
            finish(false, "Select this phone’s speaker as the media output and try again.");
        }
    }

    private void tick() {
        checkRoute();
        if (track == null) return;
        if (startedAt != 0) {
            long elapsed = SystemClock.elapsedRealtime() - startedAt;
            if (elapsed >= duration) {
                finish(true, null);
                return;
            }
            listener.onProgress(duration - elapsed, elapsed / (float) duration);
        }
        main.postDelayed(tick, 100);
    }

    private void finish(boolean completed, String message) {
        ++sequence;
        busy = false;
        startedAt = 0;
        main.removeCallbacks(tick);
        if (track != null) {
            track.removeOnRoutingChangedListener(routingListener);
            track.release();
            track = null;
        }
        restoreMediaVolume();
        if (focusHeld) {
            if (Build.VERSION.SDK_INT >= 26) {
                audio.abandonAudioFocusRequest(focusRequest);
            } else {
                audio.abandonAudioFocus(focusListener);
            }
            focusHeld = false;
        }
        focusRequest = null;
        listener.onStopped(completed, message);
    }
}
