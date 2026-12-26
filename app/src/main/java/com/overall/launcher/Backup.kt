package com.overall.launcher

import android.content.Context
import org.json.JSONObject

/** Exports/imports every setting, category and app choice as one JSON document. */
object Backup {
    private const val FORMAT = "overall-launcher"

    /** The second one is from test versions, before the app got its name. */
    private val ACCEPTED = setOf(FORMAT, "relaunch-reborn")

    fun export(ctx: Context): String {
        val settings = JSONObject()
        for ((k, v) in ctx.app.prefs.sp.all) {
            if (k == "show_hotspots") continue
            val entry = when (v) {
                is Boolean -> JSONObject().put("t", "b").put("v", v)
                is Int -> JSONObject().put("t", "i").put("v", v)
                is Long -> JSONObject().put("t", "l").put("v", v)
                is Float -> JSONObject().put("t", "f").put("v", v.toDouble())
                is String -> JSONObject().put("t", "s").put("v", v)
                else -> null
            }
            if (entry != null) settings.put(k, entry)
        }
        return JSONObject()
            .put("format", FORMAT)
            .put("version", 1)
            .put("settings", settings)
            .put("apps", ctx.app.repo.exportJson())
            .toString(2)
    }

    /** Returns null on success, or an error message. */
    fun import(ctx: Context, text: String): String? {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return "That file isn't an Overall Launcher backup."
        }
        if (root.optString("format") !in ACCEPTED) return "That file isn't an Overall Launcher backup."

        root.optJSONObject("settings")?.let { s ->
            val ed = ctx.app.prefs.sp.edit().clear()
            s.keys().forEach { k ->
                val o = s.getJSONObject(k)
                when (o.getString("t")) {
                    "b" -> ed.putBoolean(k, o.getBoolean("v"))
                    "i" -> ed.putInt(k, o.getInt("v"))
                    "l" -> ed.putLong(k, o.getLong("v"))
                    "f" -> ed.putFloat(k, o.getDouble("v").toFloat())
                    "s" -> ed.putString(k, o.getString("v"))
                }
            }
            ed.apply()
        }
        root.optJSONObject("apps")?.let { ctx.app.repo.importJson(it) }
        return null
    }
}
