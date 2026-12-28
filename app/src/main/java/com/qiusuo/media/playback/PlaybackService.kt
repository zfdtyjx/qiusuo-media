package com.qiusuo.media.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.app.NotificationCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CommandButton
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaNotification
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.collect.ImmutableList
import com.qiusuo.media.MainActivity
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/** 统一播放服务：音乐与视频共用一个 ExoPlayer + MediaSession，支持后台播放/通知栏/耳机控制。 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var mediaSession: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        // 通知（含华为/荣耀桌面的媒体大卡片、状态栏胶囊）整条都点得回到 App，并落在播放页
        runCatching { setMediaNotificationProvider(QiusuoNotificationProvider(this)) }

        val http = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val dataSourceFactory = DefaultDataSource.Factory(this, OkHttpDataSource.Factory(http))
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        playerRef = player
        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(openAppPendingIntent())
            .build()
    }

    /** 打开 App 并回到正在播放的界面（MainActivity 读这个 extra 后调 reopenCurrent）。 */
    private fun openAppPendingIntent(): PendingIntent = PendingIntent.getActivity(
        this,
        0,
        Intent(this, MainActivity::class.java).apply {
            action = Intent.ACTION_MAIN
            addCategory(Intent.CATEGORY_LAUNCHER)
            putExtra(MainActivity.EXTRA_OPEN_PLAYER, true)
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        },
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    /**
     * 兜底：部分系统（华为 HarmonyOS 媒体播控中心、胶囊）不认 MediaSession 的 sessionActivity，
     * 通知生成时在这里再硬写一次 contentIntent，并额外加一个「回到求索影音」按钮，
     * 保证从通知栏/锁屏/卡片任何入口点进来都能回 App。
     */
    private inner class QiusuoNotificationProvider(ctx: Context) :
        DefaultMediaNotificationProvider(ctx) {

        override fun addNotificationActions(
            session: MediaSession,
            mediaButtons: ImmutableList<CommandButton>,
            builder: NotificationCompat.Builder,
            actionFactory: MediaNotification.ActionFactory
        ): IntArray {
            runCatching {
                val open = openAppPendingIntent()
                builder.setContentIntent(open)
                builder.setAutoCancel(false)
                builder.addAction(android.R.drawable.ic_media_play, "回到求索影音", open)
            }
            return super.addNotificationActions(session, mediaButtons, builder, actionFactory)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = mediaSession?.player
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        releaseAudioEffect()
        playerRef = null
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }

    companion object {
        /** MediaController 拿不到 ExoPlayer 的音频会话号，所以由同进程的 Service 持有 ExoPlayer 引用，代挂系统音效。 */
        @Volatile
        private var playerRef: ExoPlayer? = null
        private val audioFx = AudioEffects()

        /** ExoPlayer 当前音频会话号（还没开始出声时可能为 0）。 */
        fun exoAudioSessionId(): Int = runCatching { playerRef?.audioSessionId ?: 0 }.getOrDefault(0)

        /** 把音效预设挂到 ExoPlayer 的音频会话；返回是否至少启用一项（标准预设=true）。 */
        fun applyAudioEffect(presetId: String): Boolean {
            val id = com.qiusuo.media.domain.AudioEffectPolicy.normalizeId(presetId)
            if (!com.qiusuo.media.domain.AudioEffectPolicy.isEnabled(id)) {
                audioFx.release()
                return true
            }
            val sid = exoAudioSessionId()
            if (sid <= 0) return false
            return audioFx.apply(sid, id)
        }

        fun releaseAudioEffect() {
            runCatching { audioFx.release() }
        }
    }
}
