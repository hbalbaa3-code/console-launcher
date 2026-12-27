package dev.darb.widgets.core

import android.content.Context
import android.os.UserManager

/**
 * After a reboot the phone is locked until the first unlock, and the app's normal storage
 * (layout, settings, files) can't be read until then. Only the athan runs in that window
 * (its receiver and service are direct-boot aware), from a copy of the prayer settings kept
 * in device-protected storage, so Fajr still sounds after a night-time restart.
 */
object DirectBoot {
    /** True once the user has unlocked the phone since it started. */
    fun unlocked(ctx: Context): Boolean =
        ctx.getSystemService(UserManager::class.java)?.isUserUnlocked != false

    /** Storage readable before the first unlock. Holds only the prayer settings copy and athan log. */
    fun storage(ctx: Context): Context = ctx.applicationContext.createDeviceProtectedStorageContext()
}
