// Connects org.saplingagent.android.ClashCore with the Go functions. Text crosses as UTF-8 bytes,
// because JNI strings do not carry the flags and emoji many proxy names contain.
#include <jni.h>
#include <stdlib.h>
#include "_cgo_export.h"

static JavaVM *machine;
static jclass core;
static jmethodID protect;

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    JNIEnv *env;
    if ((*vm)->GetEnv(vm, (void **)&env, JNI_VERSION_1_6) != JNI_OK) return JNI_ERR;
    jclass found = (*env)->FindClass(env, "org/saplingagent/android/ClashCore");
    if (found == NULL) return JNI_ERR;
    protect = (*env)->GetStaticMethodID(env, found, "protect", "(I)Z");
    if (protect == NULL) return JNI_ERR;
    core = (*env)->NewGlobalRef(env, found);
    machine = vm;
    return JNI_VERSION_1_6;
}

int saplingProtect(int descriptor) {
    JNIEnv *env;
    int attached = 0;
    if ((*machine)->GetEnv(machine, (void **)&env, JNI_VERSION_1_6) != JNI_OK) {
        if ((*machine)->AttachCurrentThread(machine, &env, NULL) != JNI_OK) return 0;
        attached = 1;
    }
    jboolean done = (*env)->CallStaticBooleanMethod(env, core, protect, (jint)descriptor);
    if ((*env)->ExceptionCheck(env)) {
        (*env)->ExceptionClear(env);
        done = JNI_FALSE;
    }
    if (attached) (*machine)->DetachCurrentThread(machine);
    return done == JNI_TRUE;
}

JNIEXPORT jbyteArray JNICALL Java_org_saplingagent_android_ClashCore_call(JNIEnv *env, jclass type, jbyteArray request) {
    jsize length = (*env)->GetArrayLength(env, request);
    jbyte *bytes = (*env)->GetByteArrayElements(env, request, NULL);
    if (bytes == NULL) return NULL;
    int size = 0;
    void *answer = saplingCall(bytes, length, &size);
    (*env)->ReleaseByteArrayElements(env, request, bytes, JNI_ABORT);
    jbyteArray result = (*env)->NewByteArray(env, size);
    if (result != NULL) (*env)->SetByteArrayRegion(env, result, 0, size, answer);
    free(answer);
    return result;
}
