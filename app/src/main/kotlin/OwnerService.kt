package com.goalguard.app

import android.app.admin.DeviceAdminService

/**
 * Does the counting when GoalGuard manages the phone. Android itself starts this service and keeps it running, without a
 * notification and without Accessibility access. It only runs for a Device Owner.
 */
class OwnerService : DeviceAdminService() {
    private var monitor: Monitor? = null

    override fun onCreate() {
        super.onCreate()
        if (!Enforcer.isDeviceOwner(this)) return
        MonitorService.createChannels(this)
        MonitorService.scheduleReset(this)
        // Android does this work now, so neither the Accessibility access nor the visible service is needed.
        GuardService.retire(this)
        MonitorService.retire(this)
        monitor = Monitor(this, woken = false, suspends = true).also { it.start() }
    }

    override fun onDestroy() {
        monitor?.stop()
        monitor = null
        super.onDestroy()
    }
}
