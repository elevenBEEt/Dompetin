// Kotlin: app.dompetin.data.PhotoCleaner.clean(Bitmap): Boolean. Cleans the bitmap in place; false leaves it as it was.
#include <android/bitmap.h>
#include <jni.h>

#include <opencv2/imgproc.hpp>

#include "clean.h"

extern "C" JNIEXPORT jboolean JNICALL
Java_app_dompetin_data_PhotoCleaner_clean(JNIEnv* env, jobject, jobject bitmap) {
    AndroidBitmapInfo info;
    if (AndroidBitmap_getInfo(env, bitmap, &info) != ANDROID_BITMAP_RESULT_SUCCESS ||
        info.format != ANDROID_BITMAP_FORMAT_RGBA_8888 || info.width < 32 || info.height < 32) {
        return JNI_FALSE;
    }
    void* pixels = nullptr;
    if (AndroidBitmap_lockPixels(env, bitmap, &pixels) != ANDROID_BITMAP_RESULT_SUCCESS) return JNI_FALSE;
    jboolean ok = JNI_FALSE;
    try {  // an exception must never cross into Java
        cv::Mat rgba(static_cast<int>(info.height), static_cast<int>(info.width), CV_8UC4, pixels, info.stride);
        const cv::Mat page = cleanPhoto(rgba);
        cv::cvtColor(page, rgba, cv::COLOR_GRAY2RGBA);
        ok = JNI_TRUE;
    } catch (...) {
    }
    AndroidBitmap_unlockPixels(env, bitmap);
    return ok;
}
