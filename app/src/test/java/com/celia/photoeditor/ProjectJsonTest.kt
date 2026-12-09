package com.celia.photoeditor

import org.junit.Assert.assertEquals
import org.junit.Test

class ProjectJsonTest {
    @Test fun projectRoundTripPreservesLayersAndEdits() {
        val layer = EditorLayer(kind = LayerKind.TEXT, content = "Celia", x = .25f, y = .75f, scale = 1.4f, rotation = 15f, visible = false)
        val original = EditorProject(id = "project-1", name = "Test", imageFile = "source.jpg", layers = listOf(layer), brightness = .2f, contrast = 1.2f, saturation = .8f)
        val decoded = ProjectJson.decode(ProjectJson.encode(original))
        assertEquals(original.id, decoded.id)
        assertEquals(original.imageFile, decoded.imageFile)
        assertEquals(original.layers, decoded.layers)
        assertEquals(original.brightness, decoded.brightness, .0001f)
        assertEquals(original.contrast, decoded.contrast, .0001f)
        assertEquals(original.saturation, decoded.saturation, .0001f)
    }
}
