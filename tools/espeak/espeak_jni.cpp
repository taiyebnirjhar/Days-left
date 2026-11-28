#include <jni.h>
#include <string>
#include "phonemize.h"

extern "C" {

JNIEXPORT jboolean JNICALL Java_com_taiyeb_daysleft_Espeak_nInit(JNIEnv *env, jclass, jstring dataDir, jstring voice) {
    const char *d = env->GetStringUTFChars(dataDir, nullptr);
    const char *v = env->GetStringUTFChars(voice, nullptr);
    bool ok = piper_init(d, v);
    env->ReleaseStringUTFChars(dataDir, d);
    env->ReleaseStringUTFChars(voice, v);
    return ok ? JNI_TRUE : JNI_FALSE;
}

// returns one int[] per sentence: the codepoints of its IPA phonemes (punctuation put back as piper-phonemize does)
JNIEXPORT jobjectArray JNICALL Java_com_taiyeb_daysleft_Espeak_nPhonemize(JNIEnv *env, jclass, jstring text, jstring voice) {
    const char *t = env->GetStringUTFChars(text, nullptr);
    const char *v = env->GetStringUTFChars(voice, nullptr);
    auto sentences = piper_phonemize(t, v);
    env->ReleaseStringUTFChars(text, t);
    env->ReleaseStringUTFChars(voice, v);
    jclass ic = env->FindClass("[I");
    jobjectArray out = env->NewObjectArray((jsize) sentences.size(), ic, nullptr);
    for (size_t i = 0; i < sentences.size(); i++) {
        jintArray a = env->NewIntArray((jsize) sentences[i].size());
        env->SetIntArrayRegion(a, 0, (jsize) sentences[i].size(), sentences[i].data());
        env->SetObjectArrayElement(out, (jsize) i, a);
        env->DeleteLocalRef(a);
    }
    return out;
}

}
