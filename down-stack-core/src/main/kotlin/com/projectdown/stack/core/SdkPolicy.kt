package com.projectdown.stack.core

import android.Manifest
import android.os.Build

/**
 * Enforces Project Down's SDK policy:
 * - minSdk is always 30 (Android 11)
 * - compileSdk is always 37 (Android 17)
 * - targetSdk is developer-configured within [MIN_SDK, COMPILE_SDK]
 */
data class SdkPolicy(
    val targetSdk: Int = DEFAULT_TARGET_SDK,
    val abiUserSpace: AbiUserSpace = AbiUserSpace.ARM64_ONLY
) {
    init {
        require(targetSdk in MIN_SDK..COMPILE_SDK) {
            "targetSdk ($targetSdk) must be between minSdk ($MIN_SDK) and compileSdk ($COMPILE_SDK)"
        }
    }

    companion object {
        const val MIN_SDK = 30
        const val COMPILE_SDK = 37
        const val DEFAULT_TARGET_SDK = 35
    }
}

/**
 * User-space native ABI policy selectable by the developer at build time.
 */
enum class AbiUserSpace(val abiFilters: List<String>) {
    /** Default modern 64-bit user space (16 KB page-size ready for Android 15-17). */
    ARM64_ONLY(listOf("arm64-v8a", "x86_64")),
    /** Optional 32-bit user space for legacy 32-bit hardware. */
    BIT32_ONLY(listOf("armeabi-v7a", "x86")),
    /** Optional universal multi-ABI build. */
    UNIVERSAL(listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"))
}

/**
 * High-level Project Down capability permissions automatically translated
 * into Android API-level-specific runtime permissions (API 30 -> 37).
 */
enum class DownPermission {
    LOCATION_PRECISE,
    LOCATION_APPROXIMATE,
    NOTIFICATIONS,
    MEDIA_IMAGES,
    MEDIA_VIDEO,
    CAMERA,
    BLUETOOTH;

    fun toAndroidPermissions(apiLevel: Int = Build.VERSION.SDK_INT): List<String> = when (this) {
        LOCATION_PRECISE -> listOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        LOCATION_APPROXIMATE -> listOf(
            Manifest.permission.ACCESS_COARSE_LOCATION
        )
        NOTIFICATIONS -> if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            emptyList()
        }
        MEDIA_IMAGES -> if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.READ_MEDIA_IMAGES)
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        MEDIA_VIDEO -> if (apiLevel >= Build.VERSION_CODES.TIRAMISU) {
            listOf(Manifest.permission.READ_MEDIA_VIDEO)
        } else {
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        CAMERA -> listOf(Manifest.permission.CAMERA)
        BLUETOOTH -> if (apiLevel >= Build.VERSION_CODES.S) {
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
        } else {
            listOf(
                Manifest.permission.BLUETOOTH,
                Manifest.permission.BLUETOOTH_ADMIN
            )
        }
    }
}
