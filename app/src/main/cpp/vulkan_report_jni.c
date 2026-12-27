// SPDX-License-Identifier: GPL-3.0-or-later
// Reports what the Vulkan loader and each physical device say about themselves, as key=value
// lines for the Kotlin side to parse. Only the Vulkan headers shipped in the NDK are used.
// libvulkan.so is opened at run time with dlopen, so a device without it (or a loader that
// refuses to start) gives "status=unavailable" and a message instead of a load failure.
//
// Keys: status, message, instance.version, instance.version.source, instance.ext.N,
// instance.layer.N, device.count, device.error, and for each device index D:
// device.D.<apiVersion|driverVersion|vendorID|deviceID|deviceType|deviceName|pipelineCacheUUID>,
// device.D.driver.<id|name|info|conformance>, device.D.feature.<name>, device.D.limit.<name>,
// device.D.ext.N, device.D.heap.N, device.D.type.N, device.D.queue.N.
// Values never contain a newline. Tabs separate the parts of a multi-part value.
#include <dlfcn.h>
#include <jni.h>
#include <pthread.h>
#include <stdarg.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>

#define VK_NO_PROTOTYPES
#include <vulkan/vulkan_core.h>

typedef struct {
    char *p;
    size_t len, cap;
} buf_t;

static buf_t b;
// One report at a time. A refresh can start a second read while an earlier one, abandoned after its
// timeout or by a cancelled load, is still writing; two threads would realloc and free the same buffer.
static pthread_mutex_t b_lock = PTHREAD_MUTEX_INITIALIZER;

__attribute__((format(printf, 1, 2))) static void put(const char *fmt, ...) {
    va_list ap;
    va_start(ap, fmt);
    va_list copy;
    va_copy(copy, ap);
    int need = vsnprintf(NULL, 0, fmt, copy);
    va_end(copy);
    if (need > 0 && b.len + (size_t)need + 1 > b.cap) {
        size_t cap = b.cap ? b.cap : 16384;
        while (cap < b.len + (size_t)need + 1) cap *= 2;
        char *grown = realloc(b.p, cap);
        if (!grown) {
            va_end(ap);
            return;
        }
        b.p = grown;
        b.cap = cap;
    }
    if (need > 0 && b.p) {
        vsnprintf(b.p + b.len, b.cap - b.len, fmt, ap);
        b.len += (size_t)need;
    }
    va_end(ap);
}

// Printable ASCII only: drivers fill these fields with arbitrary bytes, and the text goes
// into a JNI string. Anything else becomes a question mark.
static void clean(char *dst, const char *src, size_t max) {
    size_t i = 0;
    for (; i + 1 < max && src[i]; i++) {
        unsigned char c = (unsigned char)src[i];
        dst[i] = (c >= 0x20 && c < 0x7f) ? (char)c : '?';
    }
    dst[i] = '\0';
}

#define LOAD(var, type, name) var = (type)gipa(inst, name)

static const char *code_name(VkResult r) {
    switch (r) {
        case VK_ERROR_OUT_OF_HOST_MEMORY: return "VK_ERROR_OUT_OF_HOST_MEMORY";
        case VK_ERROR_OUT_OF_DEVICE_MEMORY: return "VK_ERROR_OUT_OF_DEVICE_MEMORY";
        case VK_ERROR_INITIALIZATION_FAILED: return "VK_ERROR_INITIALIZATION_FAILED";
        case VK_ERROR_LAYER_NOT_PRESENT: return "VK_ERROR_LAYER_NOT_PRESENT";
        case VK_ERROR_EXTENSION_NOT_PRESENT: return "VK_ERROR_EXTENSION_NOT_PRESENT";
        case VK_ERROR_INCOMPATIBLE_DRIVER: return "VK_ERROR_INCOMPATIBLE_DRIVER";
        case VK_ERROR_DEVICE_LOST: return "VK_ERROR_DEVICE_LOST";
        default: return "other VkResult";
    }
}

static void device_report(uint32_t d, VkPhysicalDevice dev, int have_props2,
                          PFN_vkGetPhysicalDeviceProperties gp,
                          PFN_vkGetPhysicalDeviceProperties2 gp2,
                          PFN_vkGetPhysicalDeviceFeatures gf,
                          PFN_vkGetPhysicalDeviceMemoryProperties gm,
                          PFN_vkGetPhysicalDeviceQueueFamilyProperties gq,
                          PFN_vkEnumerateDeviceExtensionProperties ge) {
    VkPhysicalDeviceProperties p;
    memset(&p, 0, sizeof p);
    gp(dev, &p);
    char name[300];
    clean(name, p.deviceName, sizeof name);
    put("device.%u.apiVersion=%u\n", d, p.apiVersion);
    put("device.%u.driverVersion=%u\n", d, p.driverVersion);
    put("device.%u.vendorID=%u\n", d, p.vendorID);
    put("device.%u.deviceID=%u\n", d, p.deviceID);
    put("device.%u.deviceType=%d\n", d, (int)p.deviceType);
    put("device.%u.deviceName=%s\n", d, name);
    put("device.%u.pipelineCacheUUID=", d);
    for (unsigned i = 0; i < VK_UUID_SIZE; i++) put("%02x", p.pipelineCacheUUID[i]);
    put("\n");

    // Device extensions first: driver properties need either Vulkan 1.2 or the extension.
    uint32_t n = 0;
    int driver_ext = 0;
    VkExtensionProperties *ex = NULL;
    if (ge && ge(dev, NULL, &n, NULL) == VK_SUCCESS && n > 0) {
        ex = calloc(n, sizeof *ex);
        if (ex && ge(dev, NULL, &n, ex) != VK_SUCCESS) n = 0;
    } else {
        n = 0;
    }
    put("device.%u.ext.count=%u\n", d, ex ? n : 0);
    for (uint32_t i = 0; ex && i < n; i++) {
        char e[VK_MAX_EXTENSION_NAME_SIZE + 1];
        clean(e, ex[i].extensionName, sizeof e);
        if (strcmp(e, "VK_KHR_driver_properties") == 0) driver_ext = 1;
        put("device.%u.ext.%u=%s\t%u\n", d, i, e, ex[i].specVersion);
    }
    free(ex);

    if (!have_props2) {
        put("device.%u.driver.status=vkGetPhysicalDeviceProperties2 is not available on this instance\n", d);
    } else if (VK_API_VERSION_MAJOR(p.apiVersion) == 1 && VK_API_VERSION_MINOR(p.apiVersion) < 2 && !driver_ext) {
        put("device.%u.driver.status=the device is Vulkan below 1.2 and lacks VK_KHR_driver_properties\n", d);
    } else {
        VkPhysicalDeviceDriverProperties dp;
        memset(&dp, 0, sizeof dp);
        dp.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_DRIVER_PROPERTIES;
        VkPhysicalDeviceProperties2 p2;
        memset(&p2, 0, sizeof p2);
        p2.sType = VK_STRUCTURE_TYPE_PHYSICAL_DEVICE_PROPERTIES_2;
        p2.pNext = &dp;
        gp2(dev, &p2);
        char dn[300], di[300];
        clean(dn, dp.driverName, sizeof dn);
        clean(di, dp.driverInfo, sizeof di);
        put("device.%u.driver.id=%d\n", d, (int)dp.driverID);
        put("device.%u.driver.name=%s\n", d, dn);
        put("device.%u.driver.info=%s\n", d, di);
        put("device.%u.driver.conformance=%u.%u.%u.%u\n", d, dp.conformanceVersion.major, dp.conformanceVersion.minor,
            dp.conformanceVersion.subminor, dp.conformanceVersion.patch);
    }

    VkPhysicalDeviceFeatures f;
    memset(&f, 0, sizeof f);
    gf(dev, &f);
#define FEAT(n) put("device.%u.feature." #n "=%u\n", d, (unsigned)f.n)
    FEAT(robustBufferAccess); FEAT(fullDrawIndexUint32); FEAT(imageCubeArray); FEAT(independentBlend);
    FEAT(geometryShader); FEAT(tessellationShader); FEAT(sampleRateShading); FEAT(dualSrcBlend);
    FEAT(logicOp); FEAT(multiDrawIndirect); FEAT(drawIndirectFirstInstance); FEAT(depthClamp);
    FEAT(depthBiasClamp); FEAT(fillModeNonSolid); FEAT(depthBounds); FEAT(wideLines);
    FEAT(largePoints); FEAT(alphaToOne); FEAT(multiViewport); FEAT(samplerAnisotropy);
    FEAT(textureCompressionETC2); FEAT(textureCompressionASTC_LDR); FEAT(textureCompressionBC);
    FEAT(occlusionQueryPrecise); FEAT(pipelineStatisticsQuery); FEAT(vertexPipelineStoresAndAtomics);
    FEAT(fragmentStoresAndAtomics); FEAT(shaderTessellationAndGeometryPointSize);
    FEAT(shaderImageGatherExtended); FEAT(shaderStorageImageExtendedFormats);
    FEAT(shaderStorageImageMultisample); FEAT(shaderStorageImageReadWithoutFormat);
    FEAT(shaderStorageImageWriteWithoutFormat); FEAT(shaderUniformBufferArrayDynamicIndexing);
    FEAT(shaderSampledImageArrayDynamicIndexing); FEAT(shaderStorageBufferArrayDynamicIndexing);
    FEAT(shaderStorageImageArrayDynamicIndexing); FEAT(shaderClipDistance); FEAT(shaderCullDistance);
    FEAT(shaderFloat64); FEAT(shaderInt64); FEAT(shaderInt16); FEAT(shaderResourceResidency);
    FEAT(shaderResourceMinLod); FEAT(sparseBinding); FEAT(sparseResidencyBuffer);
    FEAT(sparseResidencyImage2D); FEAT(sparseResidencyImage3D); FEAT(sparseResidency2Samples);
    FEAT(sparseResidency4Samples); FEAT(sparseResidency8Samples); FEAT(sparseResidency16Samples);
    FEAT(sparseResidencyAliased); FEAT(variableMultisampleRate); FEAT(inheritedQueries);
#undef FEAT

    const VkPhysicalDeviceLimits *l = &p.limits;
#define LIMU(n) put("device.%u.limit." #n "=%llu\n", d, (unsigned long long)l->n)
#define LIMF(n) put("device.%u.limit." #n "=%g\n", d, (double)l->n)
#define LIM2U(n) put("device.%u.limit." #n "=%u,%u\n", d, l->n[0], l->n[1])
#define LIM3U(n) put("device.%u.limit." #n "=%u,%u,%u\n", d, l->n[0], l->n[1], l->n[2])
#define LIM2F(n) put("device.%u.limit." #n "=%g,%g\n", d, (double)l->n[0], (double)l->n[1])
    LIMU(maxImageDimension1D); LIMU(maxImageDimension2D); LIMU(maxImageDimension3D);
    LIMU(maxImageDimensionCube); LIMU(maxImageArrayLayers); LIMU(maxTexelBufferElements);
    LIMU(maxUniformBufferRange); LIMU(maxStorageBufferRange); LIMU(maxPushConstantsSize);
    LIMU(maxMemoryAllocationCount); LIMU(maxSamplerAllocationCount); LIMU(bufferImageGranularity);
    LIMU(maxBoundDescriptorSets); LIMU(maxPerStageDescriptorSamplers);
    LIMU(maxPerStageDescriptorUniformBuffers); LIMU(maxPerStageDescriptorStorageBuffers);
    LIMU(maxPerStageDescriptorSampledImages); LIMU(maxPerStageDescriptorStorageImages);
    LIMU(maxPerStageDescriptorInputAttachments); LIMU(maxPerStageResources);
    LIMU(maxVertexInputAttributes); LIMU(maxVertexInputBindings); LIMU(maxVertexInputAttributeOffset);
    LIMU(maxVertexInputBindingStride); LIMU(maxVertexOutputComponents);
    LIMU(maxFragmentInputComponents); LIMU(maxFragmentOutputAttachments);
    LIMU(maxComputeSharedMemorySize); LIM3U(maxComputeWorkGroupCount);
    LIMU(maxComputeWorkGroupInvocations); LIM3U(maxComputeWorkGroupSize);
    LIMU(maxViewports); LIM2U(maxViewportDimensions); LIM2F(viewportBoundsRange);
    LIMU(maxFramebufferWidth); LIMU(maxFramebufferHeight); LIMU(maxFramebufferLayers);
    LIMU(maxColorAttachments); LIMU(framebufferColorSampleCounts); LIMU(framebufferDepthSampleCounts);
    LIMU(framebufferStencilSampleCounts); LIMU(sampledImageColorSampleCounts);
    LIMU(sampledImageIntegerSampleCounts); LIMU(sampledImageDepthSampleCounts);
    LIMU(storageImageSampleCounts); LIMF(maxSamplerAnisotropy); LIMF(maxSamplerLodBias);
    LIMU(minUniformBufferOffsetAlignment); LIMU(minStorageBufferOffsetAlignment);
    LIMU(minMemoryMapAlignment); LIMU(nonCoherentAtomSize); LIMF(timestampPeriod);
    LIM2F(pointSizeRange); LIM2F(lineWidthRange); LIMF(pointSizeGranularity); LIMF(lineWidthGranularity);
    LIMU(maxDrawIndexedIndexValue); LIMU(maxDrawIndirectCount); LIMU(maxSampleMaskWords);
    LIMU(maxClipDistances); LIMU(maxCullDistances); LIMU(maxCombinedClipAndCullDistances);
#undef LIMU
#undef LIMF
#undef LIM2U
#undef LIM3U
#undef LIM2F

    VkPhysicalDeviceMemoryProperties m;
    memset(&m, 0, sizeof m);
    gm(dev, &m);
    put("device.%u.heap.count=%u\n", d, m.memoryHeapCount);
    for (uint32_t i = 0; i < m.memoryHeapCount && i < VK_MAX_MEMORY_HEAPS; i++)
        put("device.%u.heap.%u=%llu\t%u\n", d, i, (unsigned long long)m.memoryHeaps[i].size, m.memoryHeaps[i].flags);
    put("device.%u.type.count=%u\n", d, m.memoryTypeCount);
    for (uint32_t i = 0; i < m.memoryTypeCount && i < VK_MAX_MEMORY_TYPES; i++)
        put("device.%u.type.%u=%u\t%u\n", d, i, m.memoryTypes[i].heapIndex, m.memoryTypes[i].propertyFlags);

    uint32_t qn = 0;
    gq(dev, &qn, NULL);
    VkQueueFamilyProperties *q = qn ? calloc(qn, sizeof *q) : NULL;
    if (q) gq(dev, &qn, q);
    put("device.%u.queue.count=%u\n", d, q ? qn : 0);
    for (uint32_t i = 0; q && i < qn; i++)
        put("device.%u.queue.%u=%u\t%u\t%u\t%ux%ux%u\n", d, i, q[i].queueFlags, q[i].queueCount, q[i].timestampValidBits,
            q[i].minImageTransferGranularity.width, q[i].minImageTransferGranularity.height,
            q[i].minImageTransferGranularity.depth);
    free(q);
}

static void report(void) {
    void *lib = dlopen("libvulkan.so", RTLD_NOW | RTLD_LOCAL);
    if (!lib) {
        const char *why = dlerror();
        char m[300];
        clean(m, why ? why : "unknown", sizeof m);
        put("status=unavailable\nmessage=dlopen of libvulkan.so failed: %s\n", m);
        return;
    }
    PFN_vkGetInstanceProcAddr gipa = (PFN_vkGetInstanceProcAddr)dlsym(lib, "vkGetInstanceProcAddr");
    if (!gipa) {
        put("status=unavailable\nmessage=libvulkan.so has no vkGetInstanceProcAddr\n");
        return;
    }
    VkInstance inst = VK_NULL_HANDLE;
    PFN_vkCreateInstance create = (PFN_vkCreateInstance)gipa(inst, "vkCreateInstance");
    PFN_vkEnumerateInstanceVersion eiv = (PFN_vkEnumerateInstanceVersion)gipa(inst, "vkEnumerateInstanceVersion");
    PFN_vkEnumerateInstanceExtensionProperties eie =
        (PFN_vkEnumerateInstanceExtensionProperties)gipa(inst, "vkEnumerateInstanceExtensionProperties");
    PFN_vkEnumerateInstanceLayerProperties eil =
        (PFN_vkEnumerateInstanceLayerProperties)gipa(inst, "vkEnumerateInstanceLayerProperties");
    if (!create) {
        put("status=unavailable\nmessage=the loader returned no vkCreateInstance\n");
        return;
    }
    put("status=ok\n");

    uint32_t version = VK_API_VERSION_1_0;
    const char *source = "default: vkEnumerateInstanceVersion is not exported, so the loader is Vulkan 1.0";
    if (eiv) {
        uint32_t v = 0;
        if (eiv(&v) == VK_SUCCESS) {
            version = v;
            source = "vkEnumerateInstanceVersion";
        } else {
            source = "default: vkEnumerateInstanceVersion failed";
        }
    }
    put("instance.version=%u\ninstance.version.source=%s\n", version, source);

    uint32_t n = 0;
    VkExtensionProperties *ex = NULL;
    int props2_ext = 0;
    if (eie && eie(NULL, &n, NULL) == VK_SUCCESS && n > 0) {
        ex = calloc(n, sizeof *ex);
        if (ex && eie(NULL, &n, ex) != VK_SUCCESS) n = 0;
    } else {
        n = 0;
    }
    put("instance.ext.count=%u\n", ex ? n : 0);
    for (uint32_t i = 0; ex && i < n; i++) {
        char e[VK_MAX_EXTENSION_NAME_SIZE + 1];
        clean(e, ex[i].extensionName, sizeof e);
        if (strcmp(e, "VK_KHR_get_physical_device_properties2") == 0) props2_ext = 1;
        put("instance.ext.%u=%s\t%u\n", i, e, ex[i].specVersion);
    }
    free(ex);

    uint32_t ln = 0;
    VkLayerProperties *ly = NULL;
    if (eil && eil(&ln, NULL) == VK_SUCCESS && ln > 0) {
        ly = calloc(ln, sizeof *ly);
        if (ly && eil(&ln, ly) != VK_SUCCESS) ln = 0;
    } else {
        ln = 0;
    }
    put("instance.layer.count=%u\n", ly ? ln : 0);
    for (uint32_t i = 0; ly && i < ln; i++) {
        char a[VK_MAX_EXTENSION_NAME_SIZE + 1], c[VK_MAX_DESCRIPTION_SIZE + 1];
        clean(a, ly[i].layerName, sizeof a);
        clean(c, ly[i].description, sizeof c);
        put("instance.layer.%u=%s\t%u\t%u\t%s\n", i, a, ly[i].specVersion, ly[i].implementationVersion, c);
    }
    free(ly);

    // Ask for the loader's own version, but no higher than the headers know about. On a 1.0
    // loader, the properties2 extension is switched on when it is listed.
    uint32_t request = version;
    if (VK_API_VERSION_MAJOR(request) > 1 || VK_API_VERSION_MINOR(request) > 3) request = VK_API_VERSION_1_3;
    const char *want_ext[1] = {"VK_KHR_get_physical_device_properties2"};
    int use_ext = VK_API_VERSION_MINOR(version) < 1 && props2_ext;
    VkApplicationInfo app;
    memset(&app, 0, sizeof app);
    app.sType = VK_STRUCTURE_TYPE_APPLICATION_INFO;
    app.pApplicationName = "tattle";
    app.apiVersion = request;
    VkInstanceCreateInfo ci;
    memset(&ci, 0, sizeof ci);
    ci.sType = VK_STRUCTURE_TYPE_INSTANCE_CREATE_INFO;
    ci.pApplicationInfo = &app;
    ci.enabledExtensionCount = use_ext ? 1 : 0;
    ci.ppEnabledExtensionNames = use_ext ? want_ext : NULL;
    VkResult r = create(&ci, NULL, &inst);
    if (r != VK_SUCCESS || inst == VK_NULL_HANDLE) {
        put("device.error=vkCreateInstance returned %d (%s)\n", (int)r, code_name(r));
        return;
    }

    PFN_vkDestroyInstance destroy = NULL;
    PFN_vkEnumeratePhysicalDevices enumerate = NULL;
    PFN_vkGetPhysicalDeviceProperties gp = NULL;
    PFN_vkGetPhysicalDeviceProperties2 gp2 = NULL;
    PFN_vkGetPhysicalDeviceFeatures gf = NULL;
    PFN_vkGetPhysicalDeviceMemoryProperties gm = NULL;
    PFN_vkGetPhysicalDeviceQueueFamilyProperties gq = NULL;
    PFN_vkEnumerateDeviceExtensionProperties ge = NULL;
    LOAD(destroy, PFN_vkDestroyInstance, "vkDestroyInstance");
    LOAD(enumerate, PFN_vkEnumeratePhysicalDevices, "vkEnumeratePhysicalDevices");
    LOAD(gp, PFN_vkGetPhysicalDeviceProperties, "vkGetPhysicalDeviceProperties");
    LOAD(gp2, PFN_vkGetPhysicalDeviceProperties2, "vkGetPhysicalDeviceProperties2");
    if (!gp2) LOAD(gp2, PFN_vkGetPhysicalDeviceProperties2, "vkGetPhysicalDeviceProperties2KHR");
    LOAD(gf, PFN_vkGetPhysicalDeviceFeatures, "vkGetPhysicalDeviceFeatures");
    LOAD(gm, PFN_vkGetPhysicalDeviceMemoryProperties, "vkGetPhysicalDeviceMemoryProperties");
    LOAD(gq, PFN_vkGetPhysicalDeviceQueueFamilyProperties, "vkGetPhysicalDeviceQueueFamilyProperties");
    LOAD(ge, PFN_vkEnumerateDeviceExtensionProperties, "vkEnumerateDeviceExtensionProperties");
    if (!enumerate || !gp || !gf || !gm || !gq) {
        put("device.error=the loader did not return the physical device functions\n");
    } else {
        uint32_t dn = 0;
        r = enumerate(inst, &dn, NULL);
        if (r != VK_SUCCESS) {
            put("device.error=vkEnumeratePhysicalDevices returned %d (%s)\n", (int)r, code_name(r));
        } else {
            VkPhysicalDevice *devs = dn ? calloc(dn, sizeof *devs) : NULL;
            if (devs) {
                r = enumerate(inst, &dn, devs);
                if (r != VK_SUCCESS && r != VK_INCOMPLETE) dn = 0;
            } else {
                dn = 0;
            }
            put("device.count=%u\n", dn);
            for (uint32_t i = 0; i < dn; i++)
                device_report(i, devs[i], gp2 != NULL && (VK_API_VERSION_MINOR(version) >= 1 || use_ext), gp, gp2, gf, gm, gq, ge);
            free(devs);
        }
    }
    if (destroy) destroy(inst, NULL);
    // libvulkan.so is left open on purpose: unloading a driver can crash on some devices.
}

JNIEXPORT jstring JNICALL
Java_io_github_paperpaladin_tattle_providers_GpuVulkanNative_nativeReport(JNIEnv *env, jobject self) {
    (void)self;
    pthread_mutex_lock(&b_lock);
    b.len = 0;
    report();
    jstring result = (*env)->NewStringUTF(env, b.p ? b.p : "status=unavailable\nmessage=no memory for the report\n");
    free(b.p);
    b.p = NULL;
    b.cap = 0;
    pthread_mutex_unlock(&b_lock);
    return result;
}
