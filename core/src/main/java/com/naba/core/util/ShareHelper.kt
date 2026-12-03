package com.naba.core.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File

object ShareHelper {

  fun shareSelfApp(context: Context, chooserTitle: String) {
    val shareText = "NABA PATCH ENGINE & NABA STORE — Advanced Android APK Analyzer, Patch Engine & App Customization Studio."
    val sharedApkFile = runCatching {
      val source = File(context.applicationInfo.sourceDir)
      if (source.exists() && source.canRead()) {
        val shareDir = File(context.cacheDir, "shared_apks").apply { mkdirs() }
        val target = File(shareDir, "NABA-PATCH-ENGINE.apk")
        source.copyTo(target, overwrite = true)
        target
      } else null
    }.getOrNull()

    if (sharedApkFile != null && sharedApkFile.exists()) {
      runCatching {
        val uri = FileProvider.getUriForFile(
          context,
          "${context.packageName}.fileprovider",
          sharedApkFile
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
          type = "application/vnd.android.package-archive"
          putExtra(Intent.EXTRA_STREAM, uri)
          putExtra(Intent.EXTRA_SUBJECT, "NABA PATCH ENGINE")
          putExtra(Intent.EXTRA_TEXT, shareText)
          addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(intent, chooserTitle).apply {
          addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        return
      }
    }

    val fallbackIntent = Intent(Intent.ACTION_SEND).apply {
      type = "text/plain"
      putExtra(Intent.EXTRA_SUBJECT, "NABA PATCH ENGINE")
      putExtra(Intent.EXTRA_TEXT, shareText)
    }
    val chooser = Intent.createChooser(fallbackIntent, chooserTitle).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
  }

  fun shareApkFile(context: Context, apkFile: File, chooserTitle: String) {
    if (!apkFile.exists()) return
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      apkFile
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = "application/vnd.android.package-archive"
      putExtra(Intent.EXTRA_STREAM, uri)
      putExtra(Intent.EXTRA_SUBJECT, apkFile.name)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, chooserTitle).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
  }

  fun openApkFile(context: Context, apkFile: File) {
    if (!apkFile.exists()) return
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      apkFile
    )
    val intent = Intent(Intent.ACTION_VIEW).apply {
      setDataAndType(uri, "application/vnd.android.package-archive")
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching {
      context.startActivity(intent)
    }.onFailure {
      shareApkFile(context, apkFile, apkFile.name)
    }
  }
}
