package com.flutetap.app.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object ScoreStore {
    private const val FILE = "scores.json"

    private fun file(ctx: Context) = File(ctx.filesDir, FILE)

    fun list(ctx: Context): MutableList<ScoreItem> {
        val out = ArrayList<ScoreItem>()
        val f = file(ctx)
        if (!f.exists()) return out
        val text = try {
            f.readText()
        } catch (e: Exception) {
            return out
        }
        val arr = try {
            JSONArray(text)
        } catch (e: Exception) {
            return out
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ScoreItem(
                    o.optString("id"),
                    o.optString("name"),
                    o.optString("notation"),
                    o.optLong("updatedAt")
                )
            )
        }
        out.sortByDescending { it.updatedAt }
        return out
    }

    fun get(ctx: Context, id: String): ScoreItem? = list(ctx).firstOrNull { it.id == id }

    fun save(ctx: Context, item: ScoreItem) {
        val all = list(ctx)
        val idx = all.indexOfFirst { it.id == item.id }
        if (idx >= 0) all[idx] = item else all.add(item)
        write(ctx, all)
    }

    fun delete(ctx: Context, id: String) {
        val all = list(ctx)
        all.removeAll { it.id == id }
        write(ctx, all)
    }

    private fun write(ctx: Context, items: List<ScoreItem>) {
        val arr = JSONArray()
        for (it in items) {
            val o = JSONObject()
            o.put("id", it.id)
            o.put("name", it.name)
            o.put("notation", it.notation)
            o.put("updatedAt", it.updatedAt)
            arr.put(o)
        }
        try {
            file(ctx).writeText(arr.toString())
        } catch (e: Exception) {
            // 忽略写入失败，下次保存会重试
        }
    }

    fun newId(): String = "s" + System.currentTimeMillis().toString(36)
}
