#include <jni.h>
#include <stdbool.h>
#include <stdint.h>
#include <stddef.h>

extern uint32_t resonate_sample_rate(void);
extern size_t resonate_loop_frames(void);
extern bool resonate_render(uint32_t mode, int16_t *output, size_t frames);

JNIEXPORT jint JNICALL
Java_com_resonate_speakercleaner_ToneEngine_sampleRate(JNIEnv *env, jclass type) {
    (void)env;
    (void)type;
    return (jint)resonate_sample_rate();
}

JNIEXPORT jshortArray JNICALL
Java_com_resonate_speakercleaner_ToneEngine_render(JNIEnv *env, jclass type, jint mode) {
    (void)type;
    size_t frames = resonate_loop_frames();
    jshortArray samples = (*env)->NewShortArray(env, (jsize)frames);
    if (samples == NULL) {
        return NULL;
    }
    jshort *output = (*env)->GetShortArrayElements(env, samples, NULL);
    if (output == NULL) {
        return NULL;
    }
    bool rendered = resonate_render((uint32_t)mode, output, frames);
    (*env)->ReleaseShortArrayElements(env, samples, output, rendered ? 0 : JNI_ABORT);
    return rendered ? samples : NULL;
}
