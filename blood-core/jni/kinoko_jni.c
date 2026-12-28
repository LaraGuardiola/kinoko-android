/* Minimal JNI shim calling the Blood cdylib (`libkinoko_blood.so`).
 * Returns raw UTF-8 jbyteArray (never Modified UTF-8 NewStringUTF) so 4-byte emoji/UTF-8 never
 * triggers ART CheckJNI aborts, and uses stack fast path + exact-size malloc retry. */
#include <jni.h>
#include <stdint.h>
#include <stdlib.h>
#include <string.h>
#include "kinoko_blood.h"

#define FAST_BUF_LEN 32768

typedef int64_t (*blood_call_fn)(uint8_t *out, size_t out_len, const void *ctx);

static jbyteArray bytes_from_buf(JNIEnv *env, const uint8_t *buf, size_t len) {
    jbyteArray arr = (*env)->NewByteArray(env, (jsize)len);
    if (!arr) return NULL;
    if (len > 0) {
        (*env)->SetByteArrayRegion(env, arr, 0, (jsize)len, (const jbyte *)buf);
    }
    return arr;
}

static jbyteArray invoke_blood(JNIEnv *env, blood_call_fn fn, const void *ctx) {
    blood_thread_enter();
    uint8_t stack_buf[FAST_BUF_LEN];
    int64_t n = fn(stack_buf, FAST_BUF_LEN, ctx);
    if (n >= 0) {
        return bytes_from_buf(env, stack_buf, (size_t)n);
    }
    size_t need = (size_t)(-n);
    uint8_t *heap_buf = (uint8_t *)malloc(need > 0 ? need : 1);
    if (!heap_buf) return bytes_from_buf(env, NULL, 0);
    int64_t n2 = fn(heap_buf, need, ctx);
    if (n2 < 0) {
        free(heap_buf);
        return bytes_from_buf(env, NULL, 0);
    }
    jbyteArray res = bytes_from_buf(env, heap_buf, (size_t)n2);
    free(heap_buf);
    return res;
}

static int64_t call_version(uint8_t *out, size_t out_len, const void *ctx) {
    (void)ctx;
    return kinoko_mobile_version(out, out_len);
}

typedef struct {
    const uint8_t *a;
    size_t a_len;
    const uint8_t *b;
    size_t b_len;
} two_slices_t;

static int64_t call_build_transcript(uint8_t *out, size_t out_len, const void *ctx) {
    const two_slices_t *s = (const two_slices_t *)ctx;
    return kinoko_mobile_build_transcript(s->a, s->a_len, out, out_len);
}

static int64_t call_apply_event(uint8_t *out, size_t out_len, const void *ctx) {
    const two_slices_t *s = (const two_slices_t *)ctx;
    return kinoko_mobile_apply_event(s->a, s->a_len, s->b, s->b_len, out, out_len);
}

static int64_t call_summarize_tool(uint8_t *out, size_t out_len, const void *ctx) {
    const two_slices_t *s = (const two_slices_t *)ctx;
    return kinoko_mobile_summarize_tool(s->a, s->a_len, s->b, s->b_len, out, out_len);
}

JNIEXPORT jbyteArray JNICALL
Java_dev_kinoko_app_data_BloodCore_nativeVersion(JNIEnv *env, jobject thiz) {
    (void)thiz;
    return invoke_blood(env, call_version, NULL);
}

JNIEXPORT jbyteArray JNICALL
Java_dev_kinoko_app_data_BloodCore_nativeBuildTranscript(JNIEnv *env, jobject thiz, jbyteArray history) {
    (void)thiz;
    jsize len = history ? (*env)->GetArrayLength(env, history) : 0;
    jbyte *ptr = (history && len > 0) ? (*env)->GetByteArrayElements(env, history, NULL) : NULL;
    two_slices_t ctx = { (const uint8_t *)ptr, (size_t)len, NULL, 0 };
    jbyteArray res = invoke_blood(env, call_build_transcript, &ctx);
    if (ptr) (*env)->ReleaseByteArrayElements(env, history, ptr, JNI_ABORT);
    return res;
}

JNIEXPORT jbyteArray JNICALL
Java_dev_kinoko_app_data_BloodCore_nativeApplyEvent(JNIEnv *env, jobject thiz, jbyteArray state, jbyteArray event) {
    (void)thiz;
    jsize s_len = state ? (*env)->GetArrayLength(env, state) : 0;
    jsize e_len = event ? (*env)->GetArrayLength(env, event) : 0;
    jbyte *s_ptr = (state && s_len > 0) ? (*env)->GetByteArrayElements(env, state, NULL) : NULL;
    jbyte *e_ptr = (event && e_len > 0) ? (*env)->GetByteArrayElements(env, event, NULL) : NULL;
    two_slices_t ctx = { (const uint8_t *)s_ptr, (size_t)s_len, (const uint8_t *)e_ptr, (size_t)e_len };
    jbyteArray res = invoke_blood(env, call_apply_event, &ctx);
    if (s_ptr) (*env)->ReleaseByteArrayElements(env, state, s_ptr, JNI_ABORT);
    if (e_ptr) (*env)->ReleaseByteArrayElements(env, event, e_ptr, JNI_ABORT);
    return res;
}

JNIEXPORT jbyteArray JNICALL
Java_dev_kinoko_app_data_BloodCore_nativeSummarizeTool(JNIEnv *env, jobject thiz, jbyteArray name, jbyteArray args) {
    (void)thiz;
    jsize n_len = name ? (*env)->GetArrayLength(env, name) : 0;
    jsize a_len = args ? (*env)->GetArrayLength(env, args) : 0;
    jbyte *n_ptr = (name && n_len > 0) ? (*env)->GetByteArrayElements(env, name, NULL) : NULL;
    jbyte *a_ptr = (args && a_len > 0) ? (*env)->GetByteArrayElements(env, args, NULL) : NULL;
    two_slices_t ctx = { (const uint8_t *)n_ptr, (size_t)n_len, (const uint8_t *)a_ptr, (size_t)a_len };
    jbyteArray res = invoke_blood(env, call_summarize_tool, &ctx);
    if (n_ptr) (*env)->ReleaseByteArrayElements(env, name, n_ptr, JNI_ABORT);
    if (a_ptr) (*env)->ReleaseByteArrayElements(env, args, a_ptr, JNI_ABORT);
    return res;
}
