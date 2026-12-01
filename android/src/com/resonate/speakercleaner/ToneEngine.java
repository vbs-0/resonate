package com.resonate.speakercleaner;

final class ToneEngine {
    static {
        System.loadLibrary("resonate");
    }

    static native int sampleRate();
    static native short[] render(int mode);

    private ToneEngine() {}
}
