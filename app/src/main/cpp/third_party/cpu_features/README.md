# cpu_features (vendored)

Upstream: https://github.com/google/cpu_features
Release tag: v0.11.0 (commit 81d13c49649f0714dd41fb56bb246398b6584085)
Licence: Apache-2.0, see LICENSE in this directory.

Apache-2.0 is compatible with GPL-3.0-or-later (the Free Software Foundation lists it
as compatible with GPLv3). Tattle as a whole stays GPL-3.0-or-later; this directory
keeps its own licence and its files are unmodified.

Copied unmodified from the tag: CMakeLists.txt, LICENSE, include/, src/, ndk_compat/
and the three cmake/*.in files. Left out: tests, bazel and zig build files, CI
scripts, the list_cpu_features program (src/utils) and the documentation. The
build never downloads anything. Tattle's own CMakeLists.txt adds this directory with
add_subdirectory, which turns off its tests, its executable and its install rules.
