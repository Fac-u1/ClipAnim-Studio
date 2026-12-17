package com.example.engine

object RustNativeBridge {
    val isNativeLoaded: Boolean = try {
        System.loadLibrary("clipanim_core")
        true
    } catch (_: UnsatisfiedLinkError) {
        false
    }

    external fun engineVersion(): String

    external fun exportCubeObj(
        name: String,
        x: Float,
        y: Float,
        rotY: Float,
        scale: Float
    ): String
}
