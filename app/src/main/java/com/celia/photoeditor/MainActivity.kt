package com.celia.photoeditor

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix as ComposeColorMatrix
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

private fun cropToAspectRatio(source: Bitmap, ratio: Float): Bitmap {
    val sourceRatio = source.width.toFloat() / source.height.toFloat()
    val cropWidth: Int
    val cropHeight: Int
    if (sourceRatio > ratio) {
        cropHeight = source.height
        cropWidth = (cropHeight * ratio).toInt().coerceAtLeast(1)
    } else {
        cropWidth = source.width
        cropHeight = (cropWidth / ratio).toInt().coerceAtLeast(1)
    }
    val left = ((source.width - cropWidth) / 2).coerceAtLeast(0)
    val top = ((source.height - cropHeight) / 2).coerceAtLeast(0)
    return Bitmap.createBitmap(source, left, top, cropWidth, cropHeight)
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { CeliaEditor() }
    }
}

@Composable
private fun CeliaEditor() {
    val context = LocalContext.current
    var project by remember { mutableStateOf<EditorProject?>(null) }
    var source by remember { mutableStateOf<Bitmap?>(null) }
    var selected by remember { mutableStateOf<String?>(null) }
    var showProjects by remember { mutableStateOf(false) }
    var showThemeSettings by remember { mutableStateOf(false) }
    var themeIndex by remember { mutableIntStateOf(context.getSharedPreferences("celia_ui", 0).getInt("theme", 0)) }
    var isArabic by remember { mutableStateOf(true) }
    var busy by remember { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selectionMask by remember { mutableStateOf<Bitmap?>(null) }
    var selectionReset by remember { mutableIntStateOf(0) }
    var editPrompt by remember { mutableStateOf("") }
    var pendingAiEdit by remember { mutableStateOf<Bitmap?>(null) }
    var undoSource by remember { mutableStateOf<Bitmap?>(null) }
    var undoProject by remember { mutableStateOf<EditorProject?>(null) }
    var savedProjects by remember { mutableStateOf(emptyList<EditorProject>()) }
    val scope = rememberCoroutineScope()
    fun openSavedProject(saved: EditorProject, closeProjects: Boolean = false) {
        busy = true
        scope.launch {
            try {
                val bmp = withContext(Dispatchers.IO) { ProjectStore.loadBitmap(context, saved.imageFile) }
                    ?: error("ملف الصورة الأصلي للمشروع غير موجود.")
                project = saved
                source = bmp
                selected = null
                if (closeProjects) showProjects = false
            } catch (e: Exception) {
                Toast.makeText(context, e.message ?: "Could not open project", Toast.LENGTH_LONG).show()
            } finally {
                busy = false
            }
        }
    }
    val pickImages = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        val current = project
        if (current != null && uris.isNotEmpty()) {
            busy = true
            scope.launch {
                try {
                    val newLayers = withContext(Dispatchers.IO) {
                        uris.mapIndexed { index, uri ->
                            val fileName = ProjectStore.importImage(context, uri, "${current.id}-layer-${java.util.UUID.randomUUID()}")
                            EditorLayer(kind = LayerKind.IMAGE, content = fileName,
                                x = (0.22f + (index % 3) * 0.28f).coerceIn(0.12f, 0.88f),
                                y = (0.30f + (index / 3) * 0.24f).coerceIn(0.15f, 0.85f), scale = 0.72f)
                        }
                    }
                    project = current.copy(layers = current.layers + newLayers, updatedAt = System.currentTimeMillis())
                    selected = newLayers.lastOrNull()?.id
                    Toast.makeText(context, if (isArabic) "تمت إضافة ${newLayers.size} صور كطبقات مستقلة" else "Added ${newLayers.size} images as separate layers", Toast.LENGTH_LONG).show()
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Could not add images", Toast.LENGTH_LONG).show()
                } finally { busy = false }
            }
        }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            busy = true
            val id = java.util.UUID.randomUUID().toString()
            scope.launch {
                try {
                    val fileName = withContext(Dispatchers.IO) { ProjectStore.importImage(context, uri, id) }
                    val bmp = withContext(Dispatchers.IO) { ProjectStore.loadBitmap(context, fileName) }
                        ?: error("تعذر قراءة الصورة المختارة.")
                    project = EditorProject(id = id, name = "Celia Project", imageFile = fileName)
                    source = bmp
                    selected = null
                } catch (e: Exception) {
                    Toast.makeText(context, e.message ?: "Could not open image", Toast.LENGTH_LONG).show()
                } finally {
                    busy = false
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        savedProjects = withContext(Dispatchers.IO) { ProjectStore.list(context) }
    }
    LaunchedEffect(project) {
        val current = project
        if (current != null) {
            delay(700)
            withContext(Dispatchers.IO) { ProjectStore.save(context, current) }
            savedProjects = withContext(Dispatchers.IO) { ProjectStore.list(context) }
        }
    }
    LaunchedEffect(project?.id) {
        pendingAiEdit = null
        undoSource = null
        undoProject = null
        selectionMask = null
        selectionMode = false
        selectionReset++
    }
    val p = project
    val base = source
    val accent = when (themeIndex) { 1 -> Color(0xFF55D6A7); 2 -> Color(0xFFFFC36B); else -> Color(0xFF9B8CFF) }
    val appBackground = when (themeIndex) { 1 -> Color(0xFF071B1B); 2 -> Color(0xFF17130F); else -> Color(0xFF0B1020) }
    val appSurface = when (themeIndex) { 1 -> Color(0xFF102B29); 2 -> Color(0xFF2A2118); else -> Color(0xFF171E32) }
    MaterialTheme(colorScheme = darkColorScheme(primary = accent, background = appBackground, surface = appSurface)) {
        Column(Modifier.fillMaxSize().background(appBackground).windowInsetsPadding(WindowInsets.safeDrawing).padding(14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.celia_logo),
                        contentDescription = "Celia Photo Editor Pro logo",
                        modifier = Modifier.size(48.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Column {
                        Text("CELIA", color = accent, fontSize = 25.sp, fontWeight = FontWeight.Black, letterSpacing = 3.sp)
                        Text("PHOTO EDITOR PRO  •  V1.9", color = Color(0xFFD9B86C), fontSize = 10.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { showThemeSettings = true }) { Text(if (isArabic) "الثيم" else "Theme", color = accent) }
                    TextButton(onClick = { isArabic = !isArabic }) { Text(if (isArabic) "EN" else "عربي") }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (isArabic) "اختيار صورة" else "Open image") }
                OutlinedButton(onClick = { showProjects = true }) { Text(if (isArabic) "مشاريعي" else "My projects") }
                OutlinedButton(enabled = p != null, onClick = {
                    if (p != null) {
                        val updated = p.copy(updatedAt = System.currentTimeMillis())
                        ProjectStore.save(context, updated)
                        project = updated
                        Toast.makeText(context, if (isArabic) "تم حفظ المشروع" else "Project saved", Toast.LENGTH_SHORT).show()
                    }
                }) { Text(if (isArabic) "حفظ" else "Save") }
            }
            Spacer(Modifier.height(12.dp))
            if (showProjects) {
                Text(if (isArabic) "المشاريع المحفوظة" else "Saved projects", color = Color.White, fontWeight = FontWeight.Bold)
                LaunchedEffect(showProjects) { if (showProjects) savedProjects = withContext(Dispatchers.IO) { ProjectStore.list(context) } }
                LazyColumn(Modifier.weight(1f)) {
                    items(savedProjects, key = { it.id }) { saved ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 5.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xFF182127)).padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).clickable {
                                openSavedProject(saved, closeProjects = true)
                            }.padding(5.dp)) {
                                Text(saved.name, color = Color.White)
                                Text("${saved.layers.size} layers", color = accent, fontSize = 11.sp)
                            }
                            TextButton(onClick = {
                                ProjectStore.delete(context, saved)
                                savedProjects = savedProjects.filterNot { it.id == saved.id }
                                if (project?.id == saved.id) {
                                    project = null
                                    source = null
                                    selected = null
                                    showProjects = false
                                }
                            }) { Text(if (isArabic) "حذف" else "Delete", color = Color(0xFFFF7777)) }
                        }
                    }
                }
                TextButton(onClick = { showProjects = false }) { Text(if (isArabic) "رجوع للمحرر" else "Back to editor") }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth().then(if (p != null) Modifier.height(250.dp) else Modifier.weight(1f)).clip(RoundedCornerShape(18.dp)).background(appSurface), contentAlignment = Alignment.Center) {
                    if (base != null && p != null) {
                        val availableWidth = (maxWidth - 16.dp).coerceAtLeast(1.dp)
                        val availableHeight = (maxHeight - 16.dp).coerceAtLeast(1.dp)
                        val imageRatio = base.width.toFloat() / base.height.toFloat()
                        val availableRatio = availableWidth.value / availableHeight.value
                        val displayWidth = if (availableRatio > imageRatio) (availableHeight.value * imageRatio).dp else availableWidth
                        val displayHeight = (displayWidth.value / imageRatio).dp
                        Box(Modifier.size(displayWidth, displayHeight), contentAlignment = Alignment.Center) {
                            Image(base.asImageBitmap(), null, Modifier.fillMaxSize(), colorFilter = ColorFilter.colorMatrix(ComposeColorMatrix(LayerRenderer.colorMatrix(p.brightness, p.contrast, p.saturation, p.filter))))
                            SelectionOverlay(imageWidth = base.width, imageHeight = base.height, enabled = selectionMode, onMaskReady = { selectionMask = it }, modifier = Modifier.fillMaxSize(), clearSignal = selectionReset + p.id.hashCode())
                            p.layers.filter { it.visible }.forEach { layer ->
                                if (layer.kind == LayerKind.IMAGE) {
                                    val overlayBitmap = remember(layer.content) { ProjectStore.loadBitmap(context, layer.content) }
                                    if (overlayBitmap != null) {
                                        val overlayWidth = displayWidth * (.36f * layer.scale)
                                        val overlayHeight = overlayWidth * (overlayBitmap.height.toFloat() / overlayBitmap.width)
                                        Image(overlayBitmap.asImageBitmap(), contentDescription = "Image layer",
                                            modifier = Modifier.align(Alignment.Center)
                                                .offset(x = ((layer.x - .5f) * displayWidth.value).dp, y = ((layer.y - .5f) * displayHeight.value).dp)
                                                .size(overlayWidth, overlayHeight)
                                                .graphicsLayer(rotationZ = layer.rotation)
                                                .clickable(enabled = !selectionMode) { selected = layer.id })
                                    }
                                } else {
                                    Text(layer.content, modifier = Modifier.align(Alignment.Center)
                                        .offset(x = ((layer.x - .5f) * displayWidth.value).dp, y = ((layer.y - .5f) * displayHeight.value).dp)
                                        .graphicsLayer(rotationZ = layer.rotation, scaleX = layer.scale, scaleY = layer.scale)
                                        .clickable(enabled = !selectionMode) { selected = layer.id },
                                        color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    } else {
                        Column(
                            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            Text(
                                if (isArabic) "مساحة إبداعك تبدأ من هنا" else "Your creative space starts here",
                                color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                                textAlign = TextAlign.Start
                            )
                            Text(
                                if (isArabic) "حرّر صورك، أضف لمستك، واحفظ أعمالك بجودة عالية." else "Edit photos, add your personal touch and export in high quality.",
                                color = Color(0xFF9EADB5), fontSize = 13.sp
                            )
                            Card(
                                modifier = Modifier.fillMaxWidth().clickable {
                                    pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                                },
                                shape = RoundedCornerShape(24.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF15383A))
                            ) {
                                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("✦  CELIA STUDIO", color = Color(0xFF65E2D8), fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 2.sp)
                                    Text(if (isArabic) "ابدأ تصميمًا جديدًا" else "Start a new design", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.Bold)
                                    Text(if (isArabic) "اختر صورة من جهازك وابدأ التعديل فورًا — بدون إنترنت." else "Choose a photo and start editing instantly — no internet required.", color = Color(0xFFD3E7E5), fontSize = 12.sp)
                                    Button(
                                        onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF20C7C1), contentColor = Color(0xFF061315))
                                    ) { Text(if (isArabic) "＋  اختيار صورة" else "＋  Choose photo", fontWeight = FontWeight.Bold) }
                                }
                            }
                            Text(if (isArabic) "أدواتك الأساسية" else "Your creative tools", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf(
                                    (if (isArabic) "الفلاتر" else "Filters") to "◉",
                                    (if (isArabic) "النصوص" else "Text") to "T"
                                ).forEach { item ->
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF19252B))
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(item.second, color = Color(0xFF20C7C1), fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                            Text(item.first, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                listOf(
                                    (if (isArabic) "قص وتدوير" else "Crop & rotate") to "▧",
                                    (if (isArabic) "استبدال العناصر AI" else "AI Replace") to "✧"
                                ).forEach { item ->
                                    Card(
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(18.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF19252B))
                                    ) {
                                        Column(Modifier.fillMaxWidth().padding(15.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Text(item.second, color = Color(0xFFD9B86C), fontSize = 25.sp, fontWeight = FontWeight.Bold)
                                            Text(item.first, color = Color.White, fontWeight = FontWeight.SemiBold)
                                        }
                                    }
                                }
                            }
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                                Text(if (isArabic) "مشاريعك الأخيرة" else "Recent projects", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                                TextButton(onClick = { showProjects = true }) { Text(if (isArabic) "عرض الكل" else "View all", color = Color(0xFF20C7C1)) }
                            }
                            if (savedProjects.isEmpty()) {
                                Text(
                                    if (isArabic) "لسه مفيش مشاريع محفوظة. أول تصميم ليك هيظهر هنا." else "No saved projects yet. Your first design will appear here.",
                                    color = Color(0xFF82929A), fontSize = 12.sp
                                )
                            } else {
                                savedProjects.take(3).forEach { saved ->
                                    Card(
                                        modifier = Modifier.fillMaxWidth().clickable {
                                            openSavedProject(saved)
                                        },
                                        shape = RoundedCornerShape(16.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color(0xFF19252B))
                                    ) {
                                        Row(Modifier.fillMaxWidth().padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                                            Text("▧", color = Color(0xFF20C7C1), fontSize = 25.sp)
                                            Spacer(Modifier.width(12.dp))
                                            Column(Modifier.weight(1f)) {
                                                Text(saved.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                                Text("${saved.layers.size} ${if (isArabic) "طبقات" else "layers"}", color = Color(0xFF91A2AA), fontSize = 11.sp)
                                            }
                                            Text("›", color = Color(0xFFD9B86C), fontSize = 24.sp)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (busy) CircularProgressIndicator(color = accent)
                }
                if (p != null) {
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val current = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                try {
                                    val rotated = withContext(Dispatchers.Default) {
                                        val matrix = Matrix().apply { postRotate(90f) }
                                        Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                                    }
                                    val newFile = withContext(Dispatchers.IO) {
                                        ProjectStore.storeBitmap(context, rotated, "${p.id}-rotate-${System.currentTimeMillis()}.png")
                                    }
                                    val moved = p.layers.map { it.copy(x = 1f - it.y, y = it.x, rotation = it.rotation + 90f) }
                                    project = p.copy(imageFile = newFile, layers = moved, updatedAt = System.currentTimeMillis())
                                    source = rotated
                                } catch (e: Exception) {
                                    Toast.makeText(context, e.message ?: "Rotate failed", Toast.LENGTH_LONG).show()
                                } finally { busy = false }
                            }
                        }) { Text(if (isArabic) "↻ تدوير" else "↻ Rotate") }
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val current = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                try {
                                    val rotated = withContext(Dispatchers.Default) {
                                        val matrix = Matrix().apply { postRotate(-90f) }
                                        Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                                    }
                                    val newFile = withContext(Dispatchers.IO) {
                                        ProjectStore.storeBitmap(context, rotated, "${p.id}-rotate-${System.currentTimeMillis()}.png")
                                    }
                                    val moved = p.layers.map { it.copy(x = it.y, y = 1f - it.x, rotation = it.rotation - 90f) }
                                    project = p.copy(imageFile = newFile, layers = moved, updatedAt = System.currentTimeMillis())
                                    source = rotated
                                } catch (e: Exception) {
                                    Toast.makeText(context, e.message ?: "Rotate failed", Toast.LENGTH_LONG).show()
                                } finally { busy = false }
                            }
                        }) { Text(if (isArabic) "↺ تدوير" else "↺ Rotate") }
                    }
                    Text(if (isArabic) "قص الصورة — نسب جاهزة" else "Crop — aspect presets", color = Color(0xFFD9B86C), fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1f to "1:1", 0.8f to "4:5", (16f / 9f) to "16:9").forEach { (ratio, label) ->
                            OutlinedButton(enabled = !busy && base != null, onClick = {
                                val current = base ?: return@OutlinedButton
                                busy = true
                                scope.launch {
                                    try {
                                        val cropped = withContext(Dispatchers.Default) { cropToAspectRatio(current, ratio) }
                                        val newFile = withContext(Dispatchers.IO) {
                                            ProjectStore.storeBitmap(context, cropped, "${p.id}-crop-${System.currentTimeMillis()}.png")
                                        }
                                        val sourceRatio = current.width.toFloat() / current.height.toFloat()
                                        val cropWidth = cropped.width.toFloat()
                                        val cropHeight = cropped.height.toFloat()
                                        val left = (current.width - cropped.width) / 2f
                                        val top = (current.height - cropped.height) / 2f
                                        val moved = p.layers.map { layer ->
                                            layer.copy(
                                                x = ((layer.x * current.width - left) / cropWidth).coerceIn(0f, 1f),
                                                y = ((layer.y * current.height - top) / cropHeight).coerceIn(0f, 1f)
                                            )
                                        }
                                        project = p.copy(imageFile = newFile, layers = moved, updatedAt = System.currentTimeMillis())
                                        source = cropped
                                        Toast.makeText(context, if (isArabic) "تم قص الصورة بنسبة $label" else "Cropped to $label", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, e.message ?: "Crop failed", Toast.LENGTH_LONG).show()
                                    } finally { busy = false }
                                }
                            }) { Text(label) }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val current = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                try {
                                    val flipped = withContext(Dispatchers.Default) {
                                        val matrix = Matrix().apply { setScale(-1f, 1f, current.width / 2f, current.height / 2f) }
                                        Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                                    }
                                    val newFile = withContext(Dispatchers.IO) {
                                        ProjectStore.storeBitmap(context, flipped, "${p.id}-flip-h-${System.currentTimeMillis()}.png")
                                    }
                                    val moved = p.layers.map { it.copy(x = 1f - it.x, rotation = -it.rotation) }
                                    project = p.copy(imageFile = newFile, layers = moved, updatedAt = System.currentTimeMillis())
                                    source = flipped
                                } catch (e: Exception) {
                                    Toast.makeText(context, e.message ?: "Flip failed", Toast.LENGTH_LONG).show()
                                } finally { busy = false }
                            }
                        }) { Text(if (isArabic) "↔ قلب أفقي" else "↔ Flip H") }
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val current = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                try {
                                    val flipped = withContext(Dispatchers.Default) {
                                        val matrix = Matrix().apply { setScale(1f, -1f, current.width / 2f, current.height / 2f) }
                                        Bitmap.createBitmap(current, 0, 0, current.width, current.height, matrix, true)
                                    }
                                    val newFile = withContext(Dispatchers.IO) {
                                        ProjectStore.storeBitmap(context, flipped, "${p.id}-flip-v-${System.currentTimeMillis()}.png")
                                    }
                                    val moved = p.layers.map { it.copy(y = 1f - it.y, rotation = -it.rotation) }
                                    project = p.copy(imageFile = newFile, layers = moved, updatedAt = System.currentTimeMillis())
                                    source = flipped
                                } catch (e: Exception) {
                                    Toast.makeText(context, e.message ?: "Flip failed", Toast.LENGTH_LONG).show()
                                } finally { busy = false }
                            }
                        }) { Text(if (isArabic) "↕ قلب رأسي" else "↕ Flip V") }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            selectionMode = !selectionMode
                            if (!selectionMode) { selectionMask = null; selectionReset++ }
                        }) { Text(if (selectionMode) "✓ إنهاء التحديد" else "✦ تحديد جزء") }
                        OutlinedButton(enabled = selectionMask != null && !busy, onClick = { selectionMask = null; selectionReset++ }) {
                            Text(if (isArabic) "مسح التحديد" else "Clear selection")
                        }
                        if (undoSource != null && undoProject != null) {
                            OutlinedButton(enabled = !busy, onClick = {
                                val previousImage = undoSource
                                val previousProject = undoProject
                                val currentProject = project
                                if (previousImage != null && previousProject != null && currentProject != null) {
                                    source = previousImage
                                    project = currentProject.copy(imageFile = previousProject.imageFile, updatedAt = System.currentTimeMillis())
                                }
                                undoSource = null
                                undoProject = null
                                Toast.makeText(context, if (isArabic) "تم التراجع عن آخر تعديل" else "Last AI edit undone", Toast.LENGTH_SHORT).show()
                            }) { Text(if (isArabic) "↶ تراجع" else "↶ Undo") }
                        }

                        Button(onClick = { pickImages.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) { Text(if (isArabic) "+ صور متعددة" else "+ Images") }
                        Button(onClick = { val layer = EditorLayer(kind = LayerKind.TEXT, content = if (isArabic) "اكتب هنا" else "Your text"); project = p.copy(layers = p.layers + layer); selected = layer.id }) { Text(if (isArabic) "+ نص" else "+ Text") }
                        Button(onClick = { val layer = EditorLayer(kind = LayerKind.STICKER, content = "✨"); project = p.copy(layers = p.layers + layer); selected = layer.id }) { Text(if (isArabic) "+ ملصق" else "+ Sticker") }
                        OutlinedButton(enabled = !busy && base != null, onClick = {
                            val current = base ?: return@OutlinedButton
                            busy = true
                            scope.launch {
                                try {
                                    val rendered = withContext(Dispatchers.Default) {
                                        LayerRenderer.render(context, p, current)
                                    }
                                    withContext(Dispatchers.IO) {
                                        ProjectStore.export(context, p, rendered)
                                    }
                                    Toast.makeText(context, if (isArabic) "تم حفظ الصورة في Pictures/CeliaPhotoEditorPro" else "Saved to Pictures/CeliaPhotoEditorPro", Toast.LENGTH_LONG).show()
                                } catch (error: Exception) {
                                    Toast.makeText(context, error.message ?: "Export failed", Toast.LENGTH_LONG).show()
                                } finally {
                                    busy = false
                                }
                            }
                        }) { Text(if (isArabic) "تصدير" else "Export") }
                    }
                    if (selectionMask != null || selectionMode) {
                        Spacer(Modifier.height(8.dp))
                        Text(if (isArabic) "التحديد بالفرشاة والاستبدال التوليدي" else "Brush selection & generative replacement", color = Color(0xFFD9B86C), fontWeight = FontWeight.Bold)
                        Text(if (isArabic) "ارسم بإصبعك فوق الجزء الذي تريد تغييره، ثم اكتب وصف البديل." else "Brush over the area you want to change, then describe the replacement.", color = Color(0xFF9EADB5), fontSize = 12.sp)
                        OutlinedTextField(
                            value = editPrompt,
                            onValueChange = { editPrompt = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text(if (isArabic) "ماذا تريد في هذا الجزء؟" else "What should appear here?") },
                            placeholder = { Text(if (isArabic) "مثال: استبدل الهاتف بساعة ذهبية" else "Example: Replace the phone with a gold watch") },
                            minLines = 2,
                            maxLines = 3
                        )
                        Button(
                            enabled = !busy && selectionMask != null && editPrompt.isNotBlank() && CeliaAiService.isConfigured(),
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val currentImage = base ?: return@Button
                                val currentMask = selectionMask ?: return@Button
                                busy = true
                                scope.launch {
                                    try {
                                        val edited = CeliaAiService.editSelectedArea(context, currentImage, currentMask, editPrompt)
                                        if (project?.id != p.id || source !== currentImage) {
                                            error("تم تغيير الصورة أو المشروع أثناء المعالجة. أعد المحاولة على الصورة الحالية.")
                                        }
                                        pendingAiEdit = edited
                                        Toast.makeText(context, if (isArabic) "النتيجة جاهزة للمراجعة" else "Edit is ready to preview", Toast.LENGTH_LONG).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(context, e.message ?: "AI edit failed", Toast.LENGTH_LONG).show()
                                    } finally { busy = false }
                                }
                            }
                        ) { Text(if (isArabic) "✦ تنفيذ التعديل بالذكاء الاصطناعي" else "✦ Generate edit") }
                        if (!CeliaAiService.isConfigured()) {
                            Text(if (isArabic) "خادم التعديل غير مضبوط بعد." else "AI edit server is not configured yet.", color = Color(0xFFFFB86B), fontSize = 11.sp)
                        }
                    }
                    Column(Modifier.fillMaxWidth().heightIn(max = 166.dp).verticalScroll(rememberScrollState())
                        .clip(RoundedCornerShape(12.dp)).background(Color(0xFF121B20)).padding(horizontal = 10.dp, vertical = 6.dp)) {
                        Text(if (isArabic) "الفلاتر الجاهزة" else "Preset filters", color = Color(0xFFD9B86C), fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf("NONE", "VIVID", "MONO", "WARM", "COOL", "VINTAGE").forEach { preset ->
                                val label = when (preset) {
                                    "NONE" -> if (isArabic) "أصلي" else "Original"
                                    "VIVID" -> if (isArabic) "حيوي" else "Vivid"
                                    "MONO" -> if (isArabic) "أبيض وأسود" else "Mono"
                                    "WARM" -> if (isArabic) "دافئ" else "Warm"
                                    "COOL" -> if (isArabic) "بارد" else "Cool"
                                    else -> if (isArabic) "كلاسيك" else "Vintage"
                                }
                                if (p.filter == preset) Button(onClick = { project = p.copy(filter = preset) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) { Text(label, fontSize = 11.sp) }
                                else OutlinedButton(onClick = { project = p.copy(filter = preset) }, contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) { Text(label, fontSize = 11.sp) }
                            }
                        }
                        Text("${if (isArabic) "السطوع" else "Brightness"}  ${p.brightness.toInt()}", color = Color.White, fontSize = 12.sp)
                        Slider(value = p.brightness.coerceIn(-100f, 100f), onValueChange = { v -> project = p.copy(brightness = v) }, valueRange = -100f..100f)
                        Text("${if (isArabic) "التباين" else "Contrast"}  ${"%.2f".format(p.contrast)}", color = Color.White, fontSize = 12.sp)
                        Slider(value = p.contrast.coerceIn(.5f, 2f), onValueChange = { v -> project = p.copy(contrast = v) }, valueRange = .5f..2f)
                        Text("${if (isArabic) "التشبّع" else "Saturation"}  ${"%.2f".format(p.saturation)}", color = Color.White, fontSize = 12.sp)
                        Slider(value = p.saturation.coerceIn(0f, 2f), onValueChange = { v -> project = p.copy(saturation = v) }, valueRange = 0f..2f)
                        TextButton(onClick = { project = p.copy(brightness = 0f, contrast = 1f, saturation = 1f, filter = "NONE") }) {
                            Text(if (isArabic) "إعادة ضبط الألوان" else "Reset adjustments")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(if (isArabic) "الطبقات — اضغط لاختيار طبقة" else "Layers — tap to select", color = Color(0xFFD9B86C), fontWeight = FontWeight.Bold)
                    LazyColumn(Modifier.heightIn(max = 145.dp)) {
                        items(p.layers.reversed(), key = { it.id }) { layer ->
                            val active = selected == layer.id
                            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).clip(RoundedCornerShape(10.dp))
                                .background(if (active) Color(0xFF203A3B) else Color(0xFF182127))
                                .clickable { selected = layer.id }.padding(horizontal = 8.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(if (layer.kind == LayerKind.IMAGE) (if (isArabic) "صورة مضافة" else "Added image") else layer.content, color = Color.White, modifier = Modifier.weight(1f))
                                TextButton(onClick = { project = p.copy(layers = p.layers.map { if (it.id == layer.id) it.copy(visible = !it.visible) else it }) }) { Text(if (layer.visible) "◉" else "○") }
                                TextButton(onClick = { project = p.copy(layers = p.layers.filterNot { it.id == layer.id }); if (selected == layer.id) selected = null }) { Text("✕", color = Color(0xFFFF7777)) }
                            }
                        }
                    }
                    val activeLayer = p.layers.firstOrNull { it.id == selected }
                    if (activeLayer != null) {
                        if (activeLayer.kind == LayerKind.TEXT) {
                            OutlinedTextField(
                                value = activeLayer.content,
                                onValueChange = { value -> project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(content = value) else it }) },
                                label = { Text(if (isArabic) "محتوى النص" else "Text content") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                        Text(if (isArabic) "حجم الطبقة" else "Layer size", color = Color.White)
                        Slider(value = activeLayer.scale.coerceIn(.5f, 3f), onValueChange = { v -> project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(scale = v) else it }) }, valueRange = .5f..3f)
                        Text(if (isArabic) "الموضع الأفقي" else "Horizontal position", color = Color.White)
                        Slider(value = activeLayer.x.coerceIn(0f, 1f), onValueChange = { v -> project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(x = v) else it }) })
                        Text(if (isArabic) "الموضع الرأسي" else "Vertical position", color = Color.White)
                        Slider(value = activeLayer.y.coerceIn(0f, 1f), onValueChange = { v -> project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(y = v) else it }) })
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(onClick = { project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(rotation = it.rotation - 15f) else it }) }) { Text("↶ 15°") }
                            OutlinedButton(onClick = { project = p.copy(layers = p.layers.map { if (it.id == activeLayer.id) it.copy(rotation = it.rotation + 15f) else it }) }) { Text("↷ 15°") }
                            OutlinedButton(onClick = {
                                val idx = p.layers.indexOfFirst { it.id == activeLayer.id }
                                if (idx < p.layers.lastIndex) { val list = p.layers.toMutableList(); val item = list.removeAt(idx); list.add(idx + 1, item); project = p.copy(layers = list) }
                            }) { Text(if (isArabic) "للأمام ↑" else "Forward ↑") }
                        }
                    }
                    }
                }
            }
        }
        if (showThemeSettings) {
            AlertDialog(
                onDismissRequest = { showThemeSettings = false },
                title = { Text(if (isArabic) "اختيار مظهر CELIA" else "Choose CELIA appearance") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(
                            (if (isArabic) "ليلي بنفسجي" else "Midnight Violet") to Color(0xFF9B8CFF),
                            (if (isArabic) "زمردي" else "Emerald Studio") to Color(0xFF55D6A7),
                            (if (isArabic) "ذهبي دافئ" else "Warm Gold") to Color(0xFFFFC36B)
                        ).forEachIndexed { index, choice ->
                            OutlinedButton(onClick = {
                                themeIndex = index
                                context.getSharedPreferences("celia_ui", 0).edit().putInt("theme", index).apply()
                                showThemeSettings = false
                            }, modifier = Modifier.fillMaxWidth()) {
                                Text("●  ${choice.first}", color = choice.second)
                                if (themeIndex == index) Text("  ✓", color = choice.second)
                            }
                        }
                    }
                },
                confirmButton = { TextButton(onClick = { showThemeSettings = false }) { Text(if (isArabic) "إغلاق" else "Close") } }
            )
        }
        pendingAiEdit?.let { edited ->
            AlertDialog(
                onDismissRequest = { if (!busy) pendingAiEdit = null },
                title = { Text(if (isArabic) "معاينة التعديل" else "Preview your edit") },
                text = {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Column(Modifier.weight(1f)) {
                            Text(if (isArabic) "قبل" else "Before", color = Color.White, fontWeight = FontWeight.Bold)
                            source?.let { original ->
                                Image(original.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth().height(150.dp))
                            }
                        }
                        Column(Modifier.weight(1f)) {
                            Text(if (isArabic) "بعد" else "After", color = Color.White, fontWeight = FontWeight.Bold)
                            Image(edited.asImageBitmap(), contentDescription = null, modifier = Modifier.fillMaxWidth().height(150.dp))
                        }
                    }
                },
                confirmButton = {
                    TextButton(enabled = !busy, onClick = {
                        val currentProject = project ?: return@TextButton
                        busy = true
                        pendingAiEdit = null
                        scope.launch {
                            try {
                                val newFile = withContext(Dispatchers.IO) {
                                    ProjectStore.storeBitmap(context, edited, "${currentProject.id}-edit-${System.currentTimeMillis()}.png")
                                }
                                undoSource = source
                                undoProject = currentProject
                                source = edited
                                project = currentProject.copy(imageFile = newFile, updatedAt = System.currentTimeMillis())
                                selectionMask = null
                                selectionMode = false
                                selectionReset++
                                editPrompt = ""
                                Toast.makeText(context, if (isArabic) "تم اعتماد التعديل" else "Edit applied", Toast.LENGTH_LONG).show()
                            } catch (e: Exception) {
                                Toast.makeText(context, e.message ?: "Could not save edit", Toast.LENGTH_LONG).show()
                            } finally { busy = false }
                        }
                    }) { Text(if (isArabic) "اعتماد" else "Apply") }
                },
                dismissButton = {
                    TextButton(enabled = !busy, onClick = { pendingAiEdit = null }) {
                        Text(if (isArabic) "رفض" else "Discard")
                    }
                }
            )
        }
    }
}
