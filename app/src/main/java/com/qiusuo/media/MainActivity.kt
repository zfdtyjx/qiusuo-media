package com.qiusuo.media

import android.Manifest
import android.content.Intent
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
        handleOpenFromNotification(intent)
    }

    /**
     * singleTask 下从通知、锁屏、华为/荣耀媒体卡片或状态栏胶囊点进来时只走 onNewIntent，
     * 不处理就会停在原来那一页，看起来就是「点了没反应」。这里统一回到正在播放的界面。
     */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleOpenFromNotification(intent)
    }

    private fun handleOpenFromNotification(intent: Intent?) {
        if (intent?.getBooleanExtra(EXTRA_OPEN_PLAYER, false) != true) return
        runCatching { vm.reopenCurrent() }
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
        // 以前用 any：只要给了视频权限就不再申请，音频权限没给会导致“歌扫不出来”还没人提示。
        // 现在少一个就再请求一次（用户拒了就每次启动问一次，直到拒绝且不再询问）。
        return perms.all { checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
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

    companion object {
        /** 通知/系统媒体卡片点进来时带这个 extra，表示「打开并回到播放页」。 */
        const val EXTRA_OPEN_PLAYER = "qiusuo.open_player"
    }
}
