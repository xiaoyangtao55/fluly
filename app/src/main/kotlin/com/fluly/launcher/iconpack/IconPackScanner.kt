package com.fluly.launcher.iconpack

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

object IconPackScanner {
    data class TemplateDrawables(
        val iconBack: Drawable?,
        val iconMask: Drawable?,
        val iconUpon: Drawable?,
        val scale: Float
    )

    private val PACK_ACTIONS = listOf(
        "org.adw.launcher.THEMES",
        "org.adw.launcher.icons.ACTION_PICK_ICON",
        "org.adw.launcher.icons.ACTION_PICK_ICON_THEME",
        "org.adw.ActivityStarter.THEMES",
        "com.novalauncher.THEME"
    )

    /**
     * 包上下文缓存。
     *
     * 自定义图标页的网格滚动时，每个可见格子都会取一次图标 drawable；若每次都
     * `createPackageContext` 一遍，滚动就会被重复的上下文构建拖慢。只缓存最近几个包
     * （换包浏览的场景也就来回那么几个），不会无限增长。
     */
    private val packContextCache = object : android.util.LruCache<String, Context>(4) {}

    private const val PACK_CONTEXT_FLAGS =
        Context.CONTEXT_IGNORE_SECURITY or Context.CONTEXT_INCLUDE_CODE

    private fun packContextFor(context: Context, packageName: String): Context =
        packContextCache.get(packageName)
            ?: context.createPackageContext(packageName, PACK_CONTEXT_FLAGS)
                .also { packContextCache.put(packageName, it) }

    fun scanInstalled(context: Context): List<IconPackDescriptor> {
        val pm = context.packageManager
        return PACK_ACTIONS
            .flatMap { action -> queryActivities(pm, action) }
            .distinctBy { it.activityInfo.packageName }
            .mapNotNull { resolveInfo ->
                runCatching {
                    IconPackDescriptor(
                        packageName = resolveInfo.activityInfo.packageName,
                        label = resolveInfo.loadLabel(pm).toString()
                            .ifBlank { resolveInfo.activityInfo.packageName }
                    )
                }.getOrNull()
            }
            .sortedBy { it.label.lowercase() }
    }

    fun loadMapping(context: Context, packageName: String): IconPackMapping? {
        return runCatching {
            val packContext = context.createPackageContext(
                packageName,
                Context.CONTEXT_IGNORE_SECURITY or Context.CONTEXT_INCLUDE_CODE
            )
            val descriptor = IconPackDescriptor(
                packageName = packageName,
                label = packContext.applicationInfo.loadLabel(context.packageManager).toString()
                    .ifBlank { packageName }
            )
            val parsed = parseAppFilter(packContext)
            if (parsed.entries.isEmpty() && !parsed.template.hasTemplate) return null
            IconPackMapping(
                descriptor = descriptor,
                componentToDrawable = parsed.entries,
                template = parsed.template
            )
        }.getOrNull()
    }

    fun loadIconDrawable(context: Context, mapping: IconPackMapping, componentKey: String): Drawable? {
        return runCatching {
            val packContext = context.createPackageContext(
                mapping.descriptor.packageName,
                Context.CONTEXT_IGNORE_SECURITY or Context.CONTEXT_INCLUDE_CODE
            )
            val drawableName = mapping.componentToDrawable[componentKey] ?: return null
            val resources = packContext.resources
            val resId = resources.getIdentifier(drawableName, "drawable", mapping.descriptor.packageName)
                .takeIf { it != 0 }
                ?: resources.getIdentifier(drawableName, "mipmap", mapping.descriptor.packageName)
            if (resId == 0) return null
            resources.getDrawable(resId, packContext.theme)
        }.getOrNull()
    }

    /**
     * 列出某个图标包里可供挑选的图标资源名（去重）。
     *
     * 名字来自 appfilter 的 `drawable` 值 —— 就是图标包作者为各应用配的图。用户从这份
     * 清单里挑一个当作某个应用的自定义图标（见 `CustomIconActivity`）。
     *
     * 传入 [preferredComponentKey]（目标应用的 `包名/类名`）时，会把该应用在图标包中对应的
     * 那张图提到第一位，省得用户在一长串名字里翻找。先按完整组件匹配，匹配不到再退回按
     * 包名匹配（同一应用的可启动入口与 appfilter 里登记的活动常常不是同一个类）。
     */
    fun listIconDrawableNames(
        context: Context,
        packageName: String,
        preferredComponentKey: String? = null,
    ): List<String> {
        val mapping = loadMapping(context, packageName) ?: return emptyList()
        val names = mapping.componentToDrawable.values
            .filter(String::isNotBlank)
            .distinct()
        val preferred = preferredComponentKey
            ?.let { preferredDrawableName(mapping.componentToDrawable, it) }
            ?: return names
        return listOf(preferred) + names.filter { it != preferred }
    }

    private fun preferredDrawableName(entries: Map<String, String>, componentKey: String): String? {
        entries[componentKey]?.let { return it }
        val pkg = componentKey.substringBefore('/')
        return entries.entries.firstOrNull { it.key.substringBefore('/') == pkg }?.value
    }

    /** 按资源名直接从图标包取一张 drawable。 */
    fun loadDrawableByName(context: Context, packageName: String, drawableName: String): Drawable? {
        return runCatching {
            val packContext = packContextFor(context.applicationContext, packageName)
            loadDrawableByName(packContext, drawableName)
        }.getOrNull()
    }

    fun loadTemplateDrawables(
        context: Context,
        mapping: IconPackMapping,
        componentKey: String
    ): TemplateDrawables? {
        return runCatching {
            val template = mapping.template
            if (!template.hasTemplate) return null
            val packContext = context.createPackageContext(
                mapping.descriptor.packageName,
                Context.CONTEXT_IGNORE_SECURITY or Context.CONTEXT_INCLUDE_CODE
            )
            val iconBack = template.iconBacks.takeIf { it.isNotEmpty() }?.let { backs ->
                val index = Math.floorMod(componentKey.hashCode(), backs.size)
                loadDrawableByName(packContext, backs[index])
            }
            val iconMask = template.iconMask?.let { loadDrawableByName(packContext, it) }
            val iconUpon = template.iconUpon?.let { loadDrawableByName(packContext, it) }
            if (iconBack == null && iconMask == null && iconUpon == null) return null
            TemplateDrawables(
                iconBack = iconBack,
                iconMask = iconMask,
                iconUpon = iconUpon,
                scale = template.scale.coerceIn(0.3f, 1.4f)
            )
        }.getOrNull()
    }

    private fun parseAppFilter(packContext: Context): ParsedAppFilter {
        val wrapped = openAppFilterParser(packContext)
            ?: return ParsedAppFilter(emptyMap(), IconPackTemplate())
        return try {
            val parser = wrapped.parser
            val entries = linkedMapOf<String, String>()
            val iconBacks = linkedSetOf<String>()
            var iconMask: String? = null
            var iconUpon: String? = null
            var scale = 1f
            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                if (eventType == XmlPullParser.START_TAG) {
                    when (parser.name) {
                        "item" -> {
                            val component = parser.getAttributeValue(null, "component").orEmpty()
                            val drawable = parser.getAttributeValue(null, "drawable").orEmpty()
                            val normalized = normalizeComponent(component)
                            if (normalized != null && drawable.isNotBlank()) {
                                entries[normalized] = drawable
                            }
                        }
                        "iconback" -> {
                            iconBacks += parser.drawableAttributeValues()
                        }
                        "iconmask" -> {
                            iconMask = parser.drawableAttributeValues().firstOrNull() ?: iconMask
                        }
                        "iconupon" -> {
                            iconUpon = parser.drawableAttributeValues().firstOrNull() ?: iconUpon
                        }
                        "scale" -> {
                            scale = parser.getAttributeValue(null, "factor")
                                ?.toFloatOrNull()
                                ?: parser.getAttributeValue(null, "value")?.toFloatOrNull()
                                    ?: scale
                        }
                    }
                }
                eventType = parser.next()
            }
            ParsedAppFilter(
                entries = entries,
                template = IconPackTemplate(
                    iconBacks = iconBacks.toList(),
                    iconMask = iconMask,
                    iconUpon = iconUpon,
                    scale = scale
                )
            )
        } finally {
            wrapped.close()
        }
    }

    private fun loadDrawableByName(packContext: Context, drawableName: String): Drawable? {
        val resources = packContext.resources
        val packageName = packContext.packageName
        val resId = resources.getIdentifier(drawableName, "drawable", packageName)
            .takeIf { it != 0 }
            ?: resources.getIdentifier(drawableName, "mipmap", packageName)
        if (resId == 0) return null
        return resources.getDrawable(resId, packContext.theme)
    }

    private fun XmlPullParser.drawableAttributeValues(): List<String> {
        val values = mutableListOf<String>()
        for (index in 0 until attributeCount) {
            val name = getAttributeName(index).orEmpty()
            val value = getAttributeValue(index).orEmpty()
            if (value.isBlank()) continue
            if (name.startsWith("img") ||
                name == "drawable" ||
                name == "iconback" ||
                name == "iconmask" ||
                name == "iconupon"
            ) {
                values += value
            }
        }
        return values
    }

    private fun openAppFilterParser(packContext: Context): AutoCloseableXmlPullParser? {
        val packageName = packContext.packageName
        val resources = packContext.resources
        val xmlId = resources.getIdentifier("appfilter", "xml", packageName)
        if (xmlId != 0) {
            return AutoCloseableXmlPullParser(resources.getXml(xmlId))
        }
        val rawId = resources.getIdentifier("appfilter", "raw", packageName)
        if (rawId != 0) {
            val stream = resources.openRawResource(rawId)
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(stream, "utf-8")
            }
            return AutoCloseableXmlPullParser(parser, stream::close)
        }
        return runCatching {
            val stream = packContext.assets.open("appfilter.xml")
            val parser = XmlPullParserFactory.newInstance().newPullParser().apply {
                setInput(stream, "utf-8")
            }
            AutoCloseableXmlPullParser(parser, stream::close)
        }.getOrNull()
    }

    private fun normalizeComponent(raw: String): String? {
        val trimmed = raw.removePrefix("ComponentInfo{").removeSuffix("}").trim()
        if (!trimmed.contains("/")) return null
        val parts = trimmed.split("/", limit = 2)
        val pkg = parts[0].trim()
        val cls = parts[1].trim().let { className ->
            when {
                className.startsWith(".") -> pkg + className
                className.contains(".") -> className
                else -> "$pkg.$className"
            }
        }
        if (pkg.isBlank() || cls.isBlank()) return null
        return "$pkg/$cls"
    }

    private fun queryActivities(pm: PackageManager, action: String) =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(Intent(action), PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(Intent(action), 0)
        }

    private class AutoCloseableXmlPullParser(
        val parser: XmlPullParser,
        private val closeAction: () -> Unit = {}
    ) : AutoCloseable {
        override fun close() {
            closeAction()
        }
    }

    private data class ParsedAppFilter(
        val entries: Map<String, String>,
        val template: IconPackTemplate
    )
}
