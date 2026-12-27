package com.musaed.assistant.executor

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.musaed.assistant.brain.AppMatcher
import com.musaed.assistant.model.AppInfo
import com.musaed.assistant.model.ExecutionResult

class AppLauncherExecutor(private val context: Context) {

    fun getInstalledApps(): List<AppInfo> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }

        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val seenPackages = hashSetOf<String>()
        val result = mutableListOf<AppInfo>()

        for (ri in resolveInfos) {
            val pkg = ri.activityInfo?.packageName ?: continue
            if (pkg == context.packageName || !seenPackages.add(pkg)) continue
            val label = ri.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
            result.add(AppInfo(label = label, packageName = pkg))
        }

        return result.sortedBy { it.label.lowercase() }
    }

    fun launchPackage(packageName: String, displayName: String? = null): ExecutionResult {
        val pm = context.packageManager
        val launchIntent = pm.getLaunchIntentForPackage(packageName)
            ?: return ExecutionResult(
                success = false,
                replyMessage = "لقيت التطبيق (${displayName ?: packageName}) بس أندرويد مش سامح بفتحه مباشرة."
            )

        return try {
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(launchIntent)
            val label = displayName ?: runCatching {
                val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getApplicationInfo(packageName, 0)
                }
                pm.getApplicationLabel(appInfo).toString()
            }.getOrDefault(packageName)

            ExecutionResult(
                success = true,
                replyMessage = "تمام، فتحتلك **$label**."
            )
        } catch (e: Exception) {
            ExecutionResult(
                success = false,
                replyMessage = "حصلت مشكلة وأنا بفتح التطبيق: ${e.localizedMessage ?: "خطأ غير معروف"}"
            )
        }
    }

    fun resolveAndLaunch(
        appQuery: String,
        resolvedPackageName: String?,
        resolvedAppName: String?,
        installedApps: List<AppInfo>,
        customAliases: Map<String, String>
    ): ExecutionResult {
        if (!resolvedPackageName.isNullOrBlank()) {
            return launchPackage(resolvedPackageName, resolvedAppName)
        }

        val matches = AppMatcher.findBestMatches(appQuery, installedApps, customAliases, limit = 4)
        val top = matches.firstOrNull()
        if (top != null && top.score >= 0.55) {
            return launchPackage(top.app.packageName, top.app.label)
        }

        val suggestions = matches.map { it.app }
        val msg = if (suggestions.isNotEmpty()) {
            "ملقتش تطبيق مطابق تماماً لـ \"$appQuery\"، هل قصدك واحد من دول؟ اضغط عليه عشان أفتحه:"
        } else {
            "ملقتش تطبيق باسم \"$appQuery\" على الموبايل. تقدر تقولي \"إيه التطبيقات المتاحة؟\" أو تضيف لقب مخصص من الإعدادات."
        }
        return ExecutionResult(
            success = false,
            replyMessage = msg,
            apps = suggestions
        )
    }
}
