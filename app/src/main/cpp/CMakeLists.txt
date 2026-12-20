# SPDX-License-Identifier: GPL-3.0-or-later
cmake_minimum_required(VERSION 3.22)
project(tattle_native C)

# Nothing here downloads anything. cpu_features is vendored as source.
# As a subproject it turns its own tests, executable and install rules off.
add_subdirectory(third_party/cpu_features)

add_library(tattle_cpu SHARED cpu_features_jni.c)
target_link_libraries(tattle_cpu PRIVATE cpu_features)

# Reproducible output: the compiler must not record the build machine's directories
# (in __FILE__, assert messages or debug info), and the linker must not add a build id.
foreach(target tattle_cpu cpu_features utils unix_based_hardware_detection)
  if(TARGET ${target})
    target_compile_options(${target} PRIVATE
      "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=/native"
      "-ffile-prefix-map=${CMAKE_BINARY_DIR}=/native-build")
  endif()
endforeach()
target_link_options(tattle_cpu PRIVATE -Wl,--build-id=none)

# Vulkan report. A second small library, so that a failure to load it cannot affect the CPU
# rows. It uses only the Vulkan headers from the NDK and opens libvulkan.so with dlopen, so
# there is nothing to link against and a device without Vulkan loads it fine.
add_library(tattle_gpu SHARED vulkan_report_jni.c)
target_compile_options(tattle_gpu PRIVATE
  "-ffile-prefix-map=${CMAKE_CURRENT_SOURCE_DIR}=/native"
  "-ffile-prefix-map=${CMAKE_BINARY_DIR}=/native-build")
target_link_options(tattle_gpu PRIVATE -Wl,--build-id=none)
