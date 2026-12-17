package com.example.meditakip.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.view.View
import android.widget.RemoteViews
import com.example.meditakip.MainActivity
import com.example.meditakip.R

class MediTakipWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateAppWidget(context, appWidgetManager, appWidgetId)
        }
    }

    companion object {
        private const val PREFS_NAME = "meditakip_widget_prefs"
        private const val KEY_TITLE = "widget_title"
        private const val KEY_SUMMARY = "widget_summary"
        private const val KEY_DOSES = "widget_doses"
        private const val KEY_WARNING = "widget_warning"

        fun saveAndRefresh(
            context: Context,
            profileName: String,
            summary: String,
            dosesText: String
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            prefs.edit()
                .putString(KEY_TITLE, "💊 MediTakip • $profileName")
                .putString(KEY_SUMMARY, summary)
                .putString(KEY_DOSES, dosesText)
                .apply()

            refreshAll(context)
        }

        fun updateWarningAndRefresh(
            context: Context,
            title: String,
            message: String
        ) {
            val formatted = listOf(title.trim(), message.trim())
                .filter { it.isNotEmpty() }
                .joinToString(": ")
                .let { if (it.isNotEmpty()) "🚨 Uyarı: $it" else "" }

            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_WARNING, formatted)
                .apply()

            refreshAll(context)
        }

        fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, MediTakipWidgetProvider::class.java)
            )
            for (id in ids) {
                updateAppWidget(context, manager, id)
            }
        }

        private fun updateAppWidget(
            context: Context,
            appWidgetManager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val title = prefs.getString(KEY_TITLE, "💊 MediTakip") ?: "💊 MediTakip"
            val summary = prefs.getString(KEY_SUMMARY, "Bugünkü doz özeti için uygulamayı açın.")
                ?: "Bugünkü doz özeti için uygulamayı açın."
            val doses = prefs.getString(KEY_DOSES, "Henüz veri yok.") ?: "Henüz veri yok."
            val warning = prefs.getString(KEY_WARNING, "").orEmpty()

            val views = RemoteViews(context.packageName, R.layout.widget_meditakip).apply {
                setTextViewText(R.id.widget_title, title)
                setTextViewText(R.id.widget_summary, summary)
                setTextViewText(R.id.widget_doses, doses)

                if (warning.isBlank()) {
                    setViewVisibility(R.id.widget_warning, View.GONE)
                } else {
                    setViewVisibility(R.id.widget_warning, View.VISIBLE)
                    setTextViewText(R.id.widget_warning, warning)
                }

                val launchIntent = Intent(context, MainActivity::class.java)
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    appWidgetId,
                    launchIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.widget_root, pendingIntent)
            }

            appWidgetManager.updateAppWidget(appWidgetId, views)
        }
    }
}
