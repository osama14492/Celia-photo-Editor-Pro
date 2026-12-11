package com.celia.photoeditor

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class LayerKind { TEXT, STICKER, IMAGE }

data class EditorLayer(
    val id: String = UUID.randomUUID().toString(),
    val kind: LayerKind,
    val content: String,
    val x: Float = 0.5f,
    val y: Float = 0.5f,
    val scale: Float = 1f,
    val rotation: Float = 0f,
    val visible: Boolean = true
)

data class EditorProject(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "My Celia Project",
    val imageFile: String,
    val layers: List<EditorLayer> = emptyList(),
    val brightness: Float = 0f,
    val contrast: Float = 1f,
    val saturation: Float = 1f,
    val filter: String = "NONE",
    val updatedAt: Long = System.currentTimeMillis()
)

object ProjectJson {
    fun encode(p: EditorProject): String {
        val root = JSONObject().put("id", p.id).put("name", p.name)
            .put("imageFile", p.imageFile).put("brightness", p.brightness)
            .put("contrast", p.contrast).put("saturation", p.saturation)
            .put("filter", p.filter).put("updatedAt", p.updatedAt)
        val arr = JSONArray()
        p.layers.forEach { l ->
            arr.put(JSONObject().put("id", l.id).put("kind", l.kind.name)
                .put("content", l.content).put("x", l.x).put("y", l.y)
                .put("scale", l.scale).put("rotation", l.rotation).put("visible", l.visible))
        }
        root.put("layers", arr)
        return root.toString(2)
    }

    fun decode(raw: String): EditorProject {
        val o = JSONObject(raw)
        val arr = o.optJSONArray("layers") ?: JSONArray()
        val layers = (0 until arr.length()).mapNotNull { i ->
            val l = arr.optJSONObject(i) ?: return@mapNotNull null
            runCatching {
                EditorLayer(
                    id = l.optString("id"), kind = LayerKind.valueOf(l.optString("kind")),
                    content = l.optString("content"), x = l.optDouble("x", .5).toFloat(),
                    y = l.optDouble("y", .5).toFloat(), scale = l.optDouble("scale", 1.0).toFloat(),
                    rotation = l.optDouble("rotation", 0.0).toFloat(), visible = l.optBoolean("visible", true)
                )
            }.getOrNull()
        }
        return EditorProject(
            id = o.optString("id"), name = o.optString("name", "My Celia Project"),
            imageFile = o.getString("imageFile"), layers = layers,
            brightness = o.optDouble("brightness", 0.0).toFloat(),
            contrast = o.optDouble("contrast", 1.0).toFloat(),
            saturation = o.optDouble("saturation", 1.0).toFloat(),
            filter = o.optString("filter", "NONE"),
            updatedAt = o.optLong("updatedAt", System.currentTimeMillis())
        )
    }
}
