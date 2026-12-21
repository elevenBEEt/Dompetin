# Source me: toolchain locations (override by exporting before sourcing).
export ANDROID_HOME="${ANDROID_HOME:-/opt/android-sdk}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"
export ANDROID_NDK_VERSION="28.2.13676358"   # pinned, see docs/ARCHITECTURE.md
export ANDROID_NDK_HOME="${ANDROID_NDK_HOME:-$ANDROID_HOME/ndk/$ANDROID_NDK_VERSION}"
export PATH="$HOME/.cargo/bin:$PATH"
