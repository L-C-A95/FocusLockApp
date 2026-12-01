package com.focus.lock

import android.app.admin.DeviceAdminReceiver

/** 设备管理员：防止直接卸载 App 绕过锁机 */
class AdminReceiver : DeviceAdminReceiver()
