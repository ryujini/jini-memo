package com.jinisoft.jinimemo.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import com.jinisoft.jinimemo.MainActivity
import com.jinisoft.jinimemo.R
import com.jinisoft.jinimemo.data.NotesLocalStore
import com.jinisoft.jinimemo.data.WidgetText
import com.jinisoft.jinimemo.settings.SettingsStore
import com.jinisoft.jinimemo.settings.ThemeMode

/**
 * 홈 화면 위젯. 가장 최근 메모(또는 위젯에 고정한 메모)의 제목·본문 미리보기를 보여 주고,
 * 눌러서 그 메모를 열거나 `+ 새 메모`로 바로 새 메모를 쓸 수 있게 합니다.
 *
 * 잠긴 메모는 내용을 가리고 `🔒 잠긴 메모`만 보여 줍니다.
 * 메모를 저장·수정·삭제·잠글 때마다 [refreshAll] 로 위젯을 바로 새로 그립니다.
 */
class MemoWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray,
    ) {
        for (id in appWidgetIds) updateWidget(context, appWidgetManager, id)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: android.os.Bundle,
    ) {
        updateWidget(context, appWidgetManager, appWidgetId)
    }

    companion object {

        /** 지금 홈 화면에 있는 위젯을 모두 새로 그립니다. 메모가 바뀔 때마다 부릅니다. */
        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(
                ComponentName(context.applicationContext, MemoWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val app = context.applicationContext
            for (id in ids) updateWidget(app, manager, id)
        }

        private fun updateWidget(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val settings = runCatching { SettingsStore(context).load() }.getOrNull()
            val theme = settings?.theme ?: ThemeMode.LIGHT
            val notes = runCatching { NotesLocalStore(context).loadVisible() }.getOrDefault(emptyList())
            val content = WidgetText.content(notes, settings?.widgetNoteId)

            val views = RemoteViews(context.packageName, R.layout.memo_widget)
            val style = WidgetStyle.of(theme)
            views.setInt(R.id.widget_root, "setBackgroundResource", style.background)
            views.setTextViewText(R.id.widget_title, content.title)
            views.setTextViewText(R.id.widget_body, content.body)
            views.setTextColor(R.id.widget_title, style.title)
            views.setTextColor(R.id.widget_body, style.body)
            views.setTextColor(R.id.widget_new, style.accent)
            views.setOnClickPendingIntent(R.id.widget_open, openNote(context, content.noteId))
            views.setOnClickPendingIntent(R.id.widget_new, newNote(context))
            manager.updateAppWidget(widgetId, views)
        }

        /** 위젯의 메모 영역을 눌렀을 때: 그 메모를 바로 엽니다. */
        private fun openNote(context: Context, noteId: String?): PendingIntent {
            val intent = if (noteId.isNullOrBlank()) {
                newNoteIntent(context)
            } else {
                Intent(context, MainActivity::class.java).apply {
                    action = MainActivity.ACTION_OPEN_NOTE
                    putExtra(MainActivity.EXTRA_NOTE_ID, noteId)
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                }
            }
            val request = if (noteId.isNullOrBlank()) {
                REQUEST_NEW
            } else {
                noteId.hashCode()
            }
            return PendingIntent.getActivity(
                context,
                request,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }

        /** `+ 새 메모`를 눌렀을 때: 빈 새 메모로 들어갑니다. */
        private fun newNote(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            REQUEST_NEW,
            newNoteIntent(context),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        private fun newNoteIntent(context: Context): Intent =
            Intent(context, MainActivity::class.java).apply {
                action = MainActivity.ACTION_NEW_NOTE
                putExtra(MainActivity.EXTRA_NEW_NOTE, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }

        private const val REQUEST_NEW = 1001
    }
}

/** 위젯 색: 앱 테마(라이트·다크·종이)에 어울리는 배경·글자색. */
object WidgetStyle {

    data class Style(
        val background: Int,
        val title: Int,
        val body: Int,
        val accent: Int,
    )

    fun of(theme: ThemeMode): Style = when (theme) {
        ThemeMode.DARK -> Style(
            background = R.drawable.widget_bg_dark,
            title = 0xFFEDE2D8.toInt(),
            body = 0xFFCDBFB2.toInt(),
            accent = 0xFFE3C4A8.toInt(),
        )
        ThemeMode.PAPER -> Style(
            background = R.drawable.widget_bg_paper,
            title = 0xFF3B2C1C.toInt(),
            body = 0xFF6B573F.toInt(),
            accent = 0xFF8A5A2B.toInt(),
        )
        ThemeMode.LIGHT -> Style(
            background = R.drawable.widget_bg_light,
            title = 0xFF201B17.toInt(),
            body = 0xFF5C5045.toInt(),
            accent = 0xFF6D4C41.toInt(),
        )
    }
}
