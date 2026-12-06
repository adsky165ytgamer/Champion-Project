package com.projectdown.stack.core

import android.Manifest
import android.os.Build
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownStackCoreTest {

    @Test
    fun `sdk policy enforces minSdk 30 and compileSdk 37 bounds`() {
        val policy = SdkPolicy(targetSdk = 35, abiUserSpace = AbiUserSpace.ARM64_ONLY)
        assertEquals(35, policy.targetSdk)
        assertEquals(listOf("arm64-v8a", "x86_64"), policy.abiUserSpace.abiFilters)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `sdk policy rejects targetSdk below 30`() {
        SdkPolicy(targetSdk = 29)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `sdk policy rejects targetSdk above 37`() {
        SdkPolicy(targetSdk = 38)
    }

    @Test
    fun `permission translation branches cleanly between Android 11 and Android 13+`() {
        // Android 11 (API 30)
        assertEquals(emptyList<String>(), DownPermission.NOTIFICATIONS.toAndroidPermissions(Build.VERSION_CODES.R))
        assertEquals(
            listOf(Manifest.permission.READ_EXTERNAL_STORAGE),
            DownPermission.MEDIA_IMAGES.toAndroidPermissions(Build.VERSION_CODES.R)
        )
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH, Manifest.permission.BLUETOOTH_ADMIN),
            DownPermission.BLUETOOTH.toAndroidPermissions(Build.VERSION_CODES.R)
        )

        // Android 12 (API 31)
        assertEquals(
            listOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT),
            DownPermission.BLUETOOTH.toAndroidPermissions(Build.VERSION_CODES.S)
        )

        // Android 13+ (API 33..37)
        assertEquals(
            listOf(Manifest.permission.POST_NOTIFICATIONS),
            DownPermission.NOTIFICATIONS.toAndroidPermissions(Build.VERSION_CODES.TIRAMISU)
        )
        assertEquals(
            listOf(Manifest.permission.READ_MEDIA_IMAGES),
            DownPermission.MEDIA_IMAGES.toAndroidPermissions(Build.VERSION_CODES.TIRAMISU)
        )
        assertTrue(
            DownPermission.LOCATION_PRECISE.toAndroidPermissions(37)
                .contains(Manifest.permission.ACCESS_FINE_LOCATION)
        )
    }
}
