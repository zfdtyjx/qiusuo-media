package com.qiusuo.media

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.qiusuo.media.ui.AppRoot
import com.qiusuo.media.ui.QiusuoTheme

class MainActivity : ComponentActivity() {

    private val vm: AppViewModel by viewModels()

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        // 只有首次授予权限且从没扫描过（lastScanAt==0）才自动扫一遍；之后启动直接看库，扫描由用户手动点
        if (hasMediaPermission() && Prefs.lastScanAt == 0L) vm.scan()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // 不再每次启动都申请权限+全量扫描：有权限时只有第一次（lastScanAt==0）自动扫描
        if (hasMediaPermission()) {
            if (Prefs.lastScanAt == 0L) vm.scan()
        } else {
            requestMediaPermissions()
        }
        setContent {
            QiusuoTheme {
                AppRoot(vm)
            }
        }
    }

    override fun onStop() {
        super.onStop()
        // 用户切到其他软件或回桌面：正在播放的视频立即暂停，不允许在别的软件里继续出声（音乐除外，可后台播）。
        // 转屏重建（isChangingConfigurations）不算切走，不能误暂停。
        if (!isChangingConfigurations) runCatching { vm.pauseVideoOnBackground() }
    }

    private fun hasMediaPermission(): Boolean {
        val perms = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU)
            arrayOf(Manifest.permission.READ_MEDIA_VIDEO, Manifest.permission.READ_MEDIA_AUDIO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
        return perms.any { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    private fun requestMediaPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(Manifest.permission.READ_MEDIA_AUDIO)
            perms.add(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
        }
        permLauncher.launch(perms.toTypedArray())
    }
}
