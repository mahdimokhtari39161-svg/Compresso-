package com.compresso.app

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.launch
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val incoming = mutableStateListOf<Uri>()
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        collectIntent(intent)
        setContent { CompressoScreen(incoming.toList()) { incoming.clear() } }
    }
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent); setIntent(intent); collectIntent(intent)
    }
    private fun collectIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> (intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM))?.let { if (!incoming.contains(it)) incoming.add(it) }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val list = intent.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)
                list?.forEach { if (!incoming.contains(it)) incoming.add(it) }
            }
        }
        intent.clipData?.let { clip -> for (i in 0 until clip.itemCount) clip.getItemAt(i).uri?.let { if (!incoming.contains(it)) incoming.add(it) } }
    }

    @Composable
    private fun CompressoScreen(shared: List<Uri>, clearShared: () -> Unit) {
        val engine = remember { CompressionEngine(this) }
        val selected = remember { mutableStateListOf<Uri>().apply { addAll(shared) } }
        var quality by remember { mutableFloatStateOf(82f) }
        var maxDimension by remember { mutableIntStateOf(1920) }
        var busy by remember { mutableStateOf(false) }
        var status by remember { mutableStateOf("فایل‌ها را انتخاب کنید یا از برنامه دیگری به Compresso بفرستید.") }
        val results = remember { mutableStateListOf<ProcessedFile>() }
        val scope = rememberCoroutineScope()
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
            uris.forEach { if (!selected.contains(it)) { selected.add(it); runCatching { contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } } }
        }
        val bg = Brush.linearGradient(listOf(Color(0xFFEAF4FF), Color(0xFFF4EDFF), Color(0xFFFFF2E7)))
        MaterialTheme(colorScheme = lightColorScheme(primary = Color(0xFF5267E8), secondary = Color(0xFFFF9B52), tertiary = Color(0xFF18A889))) {
            Surface(Modifier.fillMaxSize(), color = Color(0xFFF8FAFF)) {
                Column(Modifier.fillMaxSize().background(bg).padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(shape = RoundedCornerShape(18.dp), color = Color.White, shadowElevation = 5.dp) {
                            Icon(Icons.Rounded.FolderZip, null, Modifier.padding(12.dp).size(30.dp), tint = Color(0xFF5369E8))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Compresso", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold, color = Color(0xFF27345E))
                            Text("Make Files Smaller!", color = Color(0xFF687391), style = MaterialTheme.typography.labelLarge)
                        }
                        Surface(color = Color(0xFFE3F8F1), shape = RoundedCornerShape(50)) {
                            Text("روی دستگاه", Modifier.padding(horizontal = 10.dp, vertical = 7.dp), color = Color(0xFF16866D), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(24.dp), elevation = CardDefaults.cardElevation(2.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Text("همه فایل‌ها، یک ابزار", fontWeight = FontWeight.Bold, color = Color(0xFF27345E), style = MaterialTheme.typography.titleLarge)
                            Text("عکس • ویدئو • صوت • PDF • اسناد • ZIP", color = Color(0xFF77819B), style = MaterialTheme.typography.bodyMedium)
                            Spacer(Modifier.height(14.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FeatureChip("عکس", Icons.Rounded.Image, Color(0xFFE9EEFF))
                                FeatureChip("ویدئو", Icons.Rounded.Movie, Color(0xFFFFEFE5))
                                FeatureChip("صوت", Icons.Rounded.Headphones, Color(0xFFE5F8F1))
                                FeatureChip("PDF", Icons.Rounded.PictureAsPdf, Color(0xFFFFE9ED))
                            }
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = { picker.launch(arrayOf("*/*")) }, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
                                Icon(Icons.Rounded.Add, null); Spacer(Modifier.width(8.dp)); Text("انتخاب فایل‌ها", fontWeight = FontWeight.Bold)
                            }
                            if (selected.isNotEmpty()) {
                                TextButton(onClick = { selected.clear(); results.clear(); clearShared() }, modifier = Modifier.align(Alignment.End)) { Text("پاک کردن فهرست") }
                            }
                        }
                    }
                    Spacer(Modifier.height(14.dp))
                    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp)) {
                        Column(Modifier.padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("تنظیمات فشرده‌سازی عکس", Modifier.weight(1f), fontWeight = FontWeight.Bold, color = Color(0xFF344064))
                                Text("${quality.toInt()}٪", color = Color(0xFF5267E8), fontWeight = FontWeight.Bold)
                            }
                            Slider(value = quality, onValueChange = { quality = it }, valueRange = 45f..95f)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text("حداکثر ضلع تصویر", Modifier.weight(1f), color = Color(0xFF687391))
                                listOf(1280, 1920, 2560, 3840).forEach { size ->
                                    FilterChip(selected = maxDimension == size, onClick = { maxDimension = size }, label = { Text(if (size == 3840) "4K" else size.toString()) })
                                }
                            }
                            Text("کیفیت عکس و اندازه تصویر؛ برای ویدئو و صوت، بازرمزگذاری با تنظیمات پیش‌فرض دستگاه انجام می‌شود.", color = Color(0xFF8992A8), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text("فایل‌های انتخاب‌شده (${selected.size})", fontWeight = FontWeight.Bold, color = Color(0xFF344064))
                    LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        items(selected) { uri ->
                            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(14.dp)) {
                                Row(Modifier.fillMaxWidth().padding(11.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.InsertDriveFile, null, tint = Color(0xFF7384C7))
                                    Spacer(Modifier.width(9.dp))
                                    Text(engine.displayName(uri), Modifier.weight(1f), maxLines = 1, color = Color(0xFF3B4565))
                                    IconButton(onClick = { selected.remove(uri) }) { Icon(Icons.Rounded.Close, "حذف", tint = Color.Gray) }
                                }
                            }
                        }
                        if (selected.isEmpty()) item {
                            Text("هنوز فایلی انتخاب نشده است.", Modifier.fillMaxWidth().padding(18.dp), color = Color(0xFF8992A8))
                        }
                    }
                    if (status.isNotBlank()) Text(status, Modifier.padding(vertical = 7.dp), color = Color(0xFF52617F), style = MaterialTheme.typography.bodySmall)
                    if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                        Button(onClick = {
                            if (selected.isEmpty() || busy) return@Button
                            busy = true; results.clear()
                            scope.launch {
                                selected.toList().forEachIndexed { index, uri ->
                                    status = "در حال پردازش ${index + 1} از ${selected.size}…"
                                    runCatching { engine.compress(uri, quality.toInt(), maxDimension) }
                                        .onSuccess { results.add(it) }
                                        .onFailure { results.add(ProcessedFile(engine.displayName(uri), java.io.File(cacheDir, "failed"), 0, 0, "خطا: ${it.localizedMessage ?: "پردازش ناموفق"}")) }
                                }
                                busy = false
                                status = "پردازش تمام شد؛ اگر فایلی از قبل فشرده بوده، نسخه اصلی حفظ شده است."
                            }
                        }, enabled = selected.isNotEmpty() && !busy, modifier = Modifier.weight(1f).height(50.dp), shape = RoundedCornerShape(15.dp)) {
                            Icon(Icons.Rounded.Compress, null); Spacer(Modifier.width(7.dp)); Text("فشرده‌سازی")
                        }
                        OutlinedButton(onClick = {
                            if (results.none { it.output.exists() }) return@OutlinedButton
                            val zipped = engine.zip(results.filter { it.output.exists() })
                            shareFiles(listOf(zipped.output))
                        }, enabled = results.any { it.output.exists() } && !busy, modifier = Modifier.height(50.dp), shape = RoundedCornerShape(15.dp)) {
                            Icon(Icons.Rounded.FolderZip, null)
                        }
                    }
                    if (results.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text("نتیجه‌ها", fontWeight = FontWeight.Bold, color = Color(0xFF344064))
                        LazyColumn(Modifier.heightIn(max = 145.dp)) {
                            items(results) { item ->
                                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(item.sourceName, maxLines = 1, color = Color(0xFF344064))
                                        Text("${formatSize(item.before)} ← ${formatSize(item.after)}   •   ${item.savedPercent}٪ کاهش", color = Color(0xFF16866D), style = MaterialTheme.typography.bodySmall)
                                        if (item.note.isNotBlank()) Text(item.note, color = Color(0xFF8992A8), style = MaterialTheme.typography.labelSmall)
                                    }
                                    IconButton(onClick = { if (item.output.exists()) shareFiles(listOf(item.output)) }, enabled = item.output.exists()) { Icon(Icons.Rounded.Share, "اشتراک‌گذاری") }
                                }
                                HorizontalDivider(color = Color(0xFFE9ECF5))
                            }
                        }
                    }
                    Text("پردازش محلی • بدون نیاز به ثبت‌نام • نسخه اولیه", Modifier.align(Alignment.CenterHorizontally).padding(top = 8.dp), color = Color(0xFF9AA3B7), style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }

    @Composable
    private fun FeatureChip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color) {
        Surface(color = tint, shape = RoundedCornerShape(12.dp), modifier = Modifier.height(36.dp)) {
            Row(Modifier.padding(horizontal = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, null, Modifier.size(16.dp), tint = Color(0xFF56658D)); Spacer(Modifier.width(4.dp)); Text(label, color = Color(0xFF56658D), style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    private fun shareFiles(files: List<java.io.File>) {
        val uris = ArrayList<Uri>()
        files.forEach { file -> uris.add(FileProvider.getUriForFile(this, "${packageName}.provider", file)) }
        val intent = if (uris.size == 1) Intent(Intent.ACTION_SEND).apply { type = "*/*"; putExtra(Intent.EXTRA_STREAM, uris[0]) }
        else Intent(Intent.ACTION_SEND_MULTIPLE).apply { type = "*/*"; putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris) }
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        startActivity(Intent.createChooser(intent, "اشتراک‌گذاری با Compresso"))
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "${bytes} B"
        bytes < 1024 * 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024f)
        else -> String.format(Locale.US, "%.2f MB", bytes / (1024f * 1024f))
    }
}
