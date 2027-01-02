// SPDX-License-Identifier: GPL-3.0-or-later
// Returns what google/cpu_features detects, as key=value lines, for the architecture this
// library was built for. Keys: "arch", "feature.<name>" (0 or 1) and a few info values.
// The library keeps each flag in a signed one-bit field, which reads as -1 when set, hence "!= 0".
#include <jni.h>
#include <pthread.h>
#include <stdio.h>

#include "cpu_features_macros.h"

#if defined(CPU_FEATURES_ARCH_AARCH64)
#include "cpuinfo_aarch64.h"
#elif defined(CPU_FEATURES_ARCH_ARM)
#include "cpuinfo_arm.h"
#elif defined(CPU_FEATURES_ARCH_X86)
#include "cpuinfo_x86.h"
#endif

#define OUT_SIZE 12288

static char out[OUT_SIZE];
static size_t used;
// One call at a time: two sections loading at once would otherwise write into the same buffer.
static pthread_mutex_t out_lock = PTHREAD_MUTEX_INITIALIZER;

// NewStringUTF wants modified UTF-8, and the x86 vendor and brand strings come straight from CPUID
// (a hypervisor can put anything there). Anything but printable ASCII is written as a question mark.
static void line(const char *prefix, const char *key, const char *value) {
    if (used >= OUT_SIZE) return;
    char clean[128];
    size_t i = 0;
    for (; i + 1 < sizeof clean && value[i]; i++) {
        unsigned char c = (unsigned char)value[i];
        clean[i] = (c >= 0x20 && c < 0x7f) ? (char)c : '?';
    }
    clean[i] = '\0';
    int w = snprintf(out + used, OUT_SIZE - used, "%s%s=%s\n", prefix, key, clean);
    if (w > 0) used = (used + (size_t)w < OUT_SIZE) ? used + (size_t)w : OUT_SIZE;
}

static void number(const char *prefix, const char *key, int value) {
    char buf[16];
    snprintf(buf, sizeof buf, "%d", value);
    line(prefix, key, buf);
}

JNIEXPORT jstring JNICALL
Java_io_github_paperpaladin_tattle_providers_CpuNative_nativeFeatures(JNIEnv *env, jobject self) {
    (void)self;
    pthread_mutex_lock(&out_lock);
    used = 0;
    out[0] = '\0';
#if defined(CPU_FEATURES_ARCH_AARCH64)
    line("", "arch", "aarch64");
    Aarch64Info i = GetAarch64Info();
    number("", "implementer", i.implementer);
    number("", "variant", i.variant);
    number("", "part", i.part);
    number("", "revision", i.revision);
    for (int f = 0; f < AARCH64_LAST_; f++)
        number("feature.", GetAarch64FeaturesEnumName((Aarch64FeaturesEnum)f),
               GetAarch64FeaturesEnumValue(&i.features, (Aarch64FeaturesEnum)f) != 0);
#elif defined(CPU_FEATURES_ARCH_ARM)
    line("", "arch", "arm");
    ArmInfo i = GetArmInfo();
    number("", "implementer", i.implementer);
    number("", "architecture", i.architecture);
    number("", "variant", i.variant);
    number("", "part", i.part);
    number("", "revision", i.revision);
    for (int f = 0; f < ARM_LAST_; f++)
        number("feature.", GetArmFeaturesEnumName((ArmFeaturesEnum)f),
               GetArmFeaturesEnumValue(&i.features, (ArmFeaturesEnum)f) != 0);
#elif defined(CPU_FEATURES_ARCH_X86)
    line("", "arch", "x86");
    X86Info i = GetX86Info();
    line("", "vendor", i.vendor);
    line("", "brand", i.brand_string);
    line("", "microarchitecture", GetX86MicroarchitectureName(GetX86Microarchitecture(&i)));
    number("", "family", i.family);
    number("", "model", i.model);
    number("", "stepping", i.stepping);
    for (int f = 0; f < X86_LAST_; f++)
        number("feature.", GetX86FeaturesEnumName((X86FeaturesEnum)f),
               GetX86FeaturesEnumValue(&i.features, (X86FeaturesEnum)f) != 0);
#else
    line("", "arch", "unsupported");
#endif
    jstring result = (*env)->NewStringUTF(env, out);
    pthread_mutex_unlock(&out_lock);
    return result;
}
