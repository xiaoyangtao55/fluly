package com.fluly.launcher

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.fluly.launcher.data.repository.AppRepository
import com.fluly.launcher.i18n.FlulyComponentActivity
import com.fluly.launcher.iconpack.IconPackDescriptor
import com.fluly.launcher.iconpack.IconPackScanner
import com.fluly.launcher.ui.theme.LauncherTheme
import com.fluly.launcher.ui.theme.ProvideGlobalUiScale
import com.fluly.launcher.ui.theme.WatchLauncherTheme
import com.fluly.launcher.util.RecentsVisibility
import com.fluly.launcher.viewmodel.LauncherViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 单个应用的图标自定义页。
 *
 * 从长按菜单进入，带着 `componentKey / label / package / activity`。两条图源：
 * 本地图片（系统选择器 → 自动居中方形裁剪）与 ADW 图标包（挑一个图标固化下来）。
 * 两条路最后都编码成一张 PNG 交给 [AppRepository.setCustomIcon]，所以读取侧不区分来源。
 */
class CustomIconActivity : FlulyComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        RecentsVisibility.apply(this)
        val componentKey = intent.getStringExtra(EXTRA_COMPONENT_KEY).orEmpty()
        val label = intent.getStringExtra(EXTRA_LABEL).orEmpty()
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val activityName = intent.getStringExtra(EXTRA_ACTIVITY_NAME).orEmpty()
        if (componentKey.isBlank() || packageName.isBlank()) {
            finish()
            return
        }
        val repository = FlulyApplication.repositories(this).appRepository
        setContent {
            val vm: LauncherViewModel = viewModel()
            val themeMode by vm.themeMode.collectAsStateWithLifecycle()
            val uiStyle by vm.uiStyle.collectAsStateWithLifecycle()
            val globalUiScalePercent by vm.globalUiScalePercent.collectAsStateWithLifecycle()
            val screenShapeOverride by vm.screenShapeOverride.collectAsStateWithLifecycle()
            WatchLauncherTheme(
                themeMode = themeMode,
                uiStyle = uiStyle,
                screenShape = screenShapeOverride,
            ) {
                ProvideGlobalUiScale(globalUiScalePercent) {
                    CustomIconScreen(
                        repository = repository,
                        componentKey = componentKey,
                        label = label,
                        packageName = packageName,
                        activityName = activityName,
                        onDismiss = { finish() },
                    )
                }
            }
        }
    }

    companion object {
        private const val EXTRA_COMPONENT_KEY = "component_key"
        private const val EXTRA_LABEL = "label"
        private const val EXTRA_PACKAGE_NAME = "package_name"
        private const val EXTRA_ACTIVITY_NAME = "activity_name"

        /** 从长按菜单拉起。只对真实可启动的应用调用。 */
        fun start(context: Context, componentKey: String, label: String, packageName: String, activityName: String) {
            val intent = Intent(context, CustomIconActivity::class.java)
                .putExtra(EXTRA_COMPONENT_KEY, componentKey)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_PACKAGE_NAME, packageName)
                .putExtra(EXTRA_ACTIVITY_NAME, activityName)
            if (context !is android.app.Activity) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }
    }
}

private enum class CustomIconStage { MAIN, PACK_LIST, PACK_ICONS }

/** 覆盖图最终编码的边长。够给所有图标的显示尺寸留足余量，又不至于吃内存。 */
private const val CUSTOM_ICON_MAX_SIDE = 512

@Composable
private fun CustomIconScreen(
    repository: AppRepository,
    componentKey: String,
    label: String,
    packageName: String,
    activityName: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var stage by remember { mutableStateOf(CustomIconStage.MAIN) }
    var selectedPack by remember { mutableStateOf<IconPackDescriptor?>(null) }
    var busy by remember { mutableStateOf(false) }
    // 保存成功或清除后要重画一次预览：用一个 token 触发 produceState 重跑。
    var previewRevision by remember { mutableStateOf(0) }
    val hasCustom = remember(componentKey, previewRevision) { repository.hasCustomIcon(componentKey) }

    fun applyPng(png: ByteArray?) {
        if (png == null) {
            Toast.makeText(context, R.string.custom_icon_save_failed, Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            busy = true
            val ok = withContext(Dispatchers.IO) { repository.setCustomIcon(componentKey, png) }
            busy = false
            if (ok) {
                previewRevision += 1
                Toast.makeText(context, R.string.custom_icon_saved, Toast.LENGTH_SHORT).show()
                onDismiss()
            } else {
                Toast.makeText(context, R.string.custom_icon_save_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 选本地图片：进系统选择器，拿到 uri 后自动居中裁剪成方形并编码为 PNG。
    val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val png = withContext(Dispatchers.IO) {
                CustomIconBitmap.encodeLocalImage(context.contentResolver, uri, CUSTOM_ICON_MAX_SIDE)
            }
            busy = false
            applyPng(png)
        }
    }

    BackHandler(enabled = stage != CustomIconStage.MAIN) {
        stage = CustomIconStage.MAIN
        selectedPack = null
    }

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when (stage) {
            CustomIconStage.MAIN -> CustomIconMain(
                repository = repository,
                componentKey = componentKey,
                label = label,
                packageName = packageName,
                activityName = activityName,
                previewRevision = previewRevision,
                hasCustom = hasCustom,
                busy = busy,
                onPickLocal = { localPicker.launch(arrayOf("image/*")) },
                onPickPack = { stage = CustomIconStage.PACK_LIST },
                onReset = {
                    scope.launch {
                        busy = true
                        val ok = withContext(Dispatchers.IO) { repository.clearCustomIcon(componentKey) }
                        busy = false
                        if (ok) {
                            previewRevision += 1
                            onDismiss()
                        }
                    }
                },
                onDismiss = onDismiss,
            )

            CustomIconStage.PACK_LIST -> IconPackList(
                onBack = { stage = CustomIconStage.MAIN },
                onSelectPack = { pack ->
                    selectedPack = pack
                    stage = CustomIconStage.PACK_ICONS
                },
            )

            CustomIconStage.PACK_ICONS -> {
                val pack = selectedPack
                if (pack == null) {
                    stage = CustomIconStage.PACK_LIST
                } else {
                    IconPackIconGrid(
                        pack = pack,
                        componentKey = componentKey,
                        busy = busy,
                        onBack = { stage = CustomIconStage.PACK_LIST },
                        onSelectIcon = { drawableName ->
                            scope.launch {
                                busy = true
                                val png = withContext(Dispatchers.IO) {
                                    val drawable = IconPackScanner.loadDrawableByName(
                                        context,
                                        pack.packageName,
                                        drawableName,
                                    )
                                    CustomIconBitmap.encodeDrawable(drawable, CUSTOM_ICON_MAX_SIDE)
                                }
                                busy = false
                                applyPng(png)
                            }
                        },
                    )
                }
            }
        }
        if (busy) {
            Box(
                modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun CustomIconMain(
    repository: AppRepository,
    componentKey: String,
    label: String,
    packageName: String,
    activityName: String,
    previewRevision: Int,
    hasCustom: Boolean,
    busy: Boolean,
    onPickLocal: () -> Unit,
    onPickPack: () -> Unit,
    onReset: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val preview by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = componentKey,
        key2 = previewRevision,
    ) {
        value = withContext(Dispatchers.IO) {
            repository.customIconPath(componentKey)
                ?.let { path -> BitmapFactory.decodeFile(path) }
                ?.asImageBitmap()
                ?: loadAppIcon(context, packageName, activityName)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = label.ifBlank { stringResource(R.string.custom_icon_title) },
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 16.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Box(
            modifier = Modifier.size(96.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            preview?.let { image ->
                Image(
                    bitmap = image,
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop,
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))

        MenuButton(stringResource(R.string.custom_icon_pick_local), enabled = !busy, onClick = onPickLocal)
        MenuButton(stringResource(R.string.custom_icon_pick_pack), enabled = !busy, onClick = onPickPack)
        if (hasCustom) {
            MenuButton(
                text = stringResource(R.string.custom_icon_reset),
                enabled = !busy,
                onClick = onReset,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = onDismiss) {
            Text(stringResource(R.string.shortcut_menu_rename_cancel))
        }
    }
}

@Composable
private fun IconPackList(
    onBack: () -> Unit,
    onSelectPack: (IconPackDescriptor) -> Unit,
) {
    val context = LocalContext.current
    val packs by produceState<List<IconPackDescriptor>>(initialValue = emptyList(), key1 = Unit) {
        value = withContext(Dispatchers.IO) { IconPackScanner.scanInstalled(context) }
    }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp, vertical = 12.dp)) {
        ScreenTitle(stringResource(R.string.custom_icon_pack_list_title))
        if (packs.isEmpty()) {
            Text(
                stringResource(R.string.custom_icon_no_packs),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(packs, key = { it.packageName }) { pack ->
                    MenuButton(pack.label, onClick = { onSelectPack(pack) })
                }
            }
        }
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.custom_icon_back))
        }
    }
}

@Composable
private fun IconPackIconGrid(
    pack: IconPackDescriptor,
    componentKey: String,
    busy: Boolean,
    onBack: () -> Unit,
    onSelectIcon: (String) -> Unit,
) {
    val context = LocalContext.current
    val names by produceState<List<String>>(initialValue = emptyList(), key1 = pack.packageName, key2 = componentKey) {
        value = withContext(Dispatchers.IO) {
            IconPackScanner.listIconDrawableNames(context, pack.packageName, componentKey)
        }
    }
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp)) {
        ScreenTitle(pack.label)
        if (names.isEmpty()) {
            Text(
                stringResource(R.string.custom_icon_pack_empty),
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 13.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(top = 24.dp),
            )
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxWidth().weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(names, key = { it }) { drawableName ->
                    PackIconCell(
                        packageName = pack.packageName,
                        drawableName = drawableName,
                        enabled = !busy,
                        onClick = { onSelectIcon(drawableName) },
                    )
                }
            }
        }
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.custom_icon_back))
        }
    }
}

@Composable
private fun PackIconCell(
    packageName: String,
    drawableName: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = packageName,
        key2 = drawableName,
    ) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                IconPackScanner.loadDrawableByName(context, packageName, drawableName)
                    ?.let { CustomIconBitmap.drawableToImageBitmap(it, 128) }
            }.getOrNull()
        }
    }
    Box(
        modifier = Modifier
            .size(72.dp)
            .clip(LauncherTheme.style.compactShape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        image?.let {
            Image(
                bitmap = it,
                contentDescription = drawableName,
                modifier = Modifier.size(56.dp).clip(CircleShape),
                contentScale = ContentScale.Crop,
            )
        }
    }
}

@Composable
private fun ScreenTitle(text: String) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.onBackground,
        fontSize = 15.sp,
        textAlign = TextAlign.Center,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
    )
}

@Composable
private fun MenuButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 1f else 0.5f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = MaterialTheme.colorScheme.onSurface,
            fontSize = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun loadAppIcon(context: Context, packageName: String, activityName: String): ImageBitmap? {
    val pm = context.packageManager
    val drawable: Drawable? = runCatching {
        if (activityName.isNotBlank()) {
            pm.getActivityIcon(ComponentName(packageName, activityName))
        } else {
            pm.getApplicationIcon(packageName)
        }
    }.getOrNull()
    return drawable?.let { CustomIconBitmap.drawableToImageBitmap(it, 128) }
}

/**
 * 把各种图源统一成「一张方形 PNG」。
 *
 * 本地图片走居中方形裁剪（自动、不弹裁剪框 —— 手表屏幕上再放一个可拖动裁剪框得不偿失，
 * 原图可以事先裁好）；图标包图标直接拉伸进方形画布。最终形状（圆形）由 AppRepository
 * 的图标管线统一施加，这里只保证内容方正。
 */
internal object CustomIconBitmap {
    fun encodeLocalImage(
        resolver: android.content.ContentResolver,
        uri: Uri,
        maxSide: Int,
    ): ByteArray? {
        val bitmap = decodeCenterSquare(resolver, uri, maxSide) ?: return null
        return try {
            bitmapToPng(bitmap)
        } finally {
            bitmap.recycle()
        }
    }

    fun encodeDrawable(drawable: Drawable?, maxSide: Int): ByteArray? {
        drawable ?: return null
        val bitmap = Bitmap.createBitmap(maxSide, maxSide, Bitmap.Config.ARGB_8888)
        return try {
            val canvas = Canvas(bitmap)
            if (drawable is BitmapDrawable) {
                canvas.drawBitmap(drawable.bitmap, null, android.graphics.Rect(0, 0, maxSide, maxSide), null)
            } else {
                drawable.setBounds(0, 0, maxSide, maxSide)
                drawable.draw(canvas)
            }
            bitmapToPng(bitmap)
        } catch (_: Throwable) {
            null
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    fun drawableToImageBitmap(drawable: Drawable, size: Int): ImageBitmap? {
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, size, size)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    private fun decodeCenterSquare(
        resolver: android.content.ContentResolver,
        uri: Uri,
        maxSide: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // 采样按最长边算：即使图片很宽，也不会把一张超大原图整张解码出来。
        var sampleSize = 1
        while (
            bounds.outWidth / (sampleSize * 2) >= maxSide * 2 ||
            bounds.outHeight / (sampleSize * 2) >= maxSide * 2
        ) {
            sampleSize *= 2
        }
        val full = runCatching {
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply { inSampleSize = sampleSize },
                )
            }
        }.getOrNull() ?: return null

        val side = minOf(full.width, full.height)
        if (side <= 0) {
            full.recycle()
            return null
        }
        val left = (full.width - side) / 2
        val top = (full.height - side) / 2
        val square = runCatching { Bitmap.createBitmap(full, left, top, side, side) }.getOrNull()
        if (square == null) {
            full.recycle()
            return null
        }
        if (square !== full) full.recycle()
        val scaled = runCatching {
            Bitmap.createScaledBitmap(square, maxSide, maxSide, true)
        }.getOrNull()
        if (scaled == null) {
            square.recycle()
            return null
        }
        if (scaled !== square) square.recycle()
        return scaled
    }

    private fun bitmapToPng(bitmap: Bitmap): ByteArray? = runCatching {
        java.io.ByteArrayOutputStream().use { output ->
            if (!bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)) return null
            output.toByteArray()
        }
    }.getOrNull()
}
