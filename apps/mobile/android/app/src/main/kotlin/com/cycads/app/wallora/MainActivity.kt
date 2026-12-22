package com.cycads.app.wallora

import android.app.Activity
import android.app.DownloadManager
import android.app.WallpaperManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import io.flutter.embedding.android.FlutterActivity
import io.flutter.embedding.engine.FlutterEngine
import io.flutter.plugin.common.MethodChannel
import java.io.File
import java.io.FileOutputStream

class MainActivity : FlutterActivity() {
    private val channelName = "wallora/native"
    private var pendingPickResult: MethodChannel.Result? = null
    private var pendingPickMaxSize: Int = 2048
    private var downloadId: Long = -1L
    private var downloadReceiver: BroadcastReceiver? = null

    override fun configureFlutterEngine(flutterEngine: FlutterEngine) {
        super.configureFlutterEngine(flutterEngine)
        MethodChannel(flutterEngine.dartExecutor.binaryMessenger, channelName).setMethodCallHandler { call, result ->
            try {
                when (call.method) {
                    "saveToGallery" -> {
                        val bytes = call.argument<ByteArray>("bytes")
                        val fileName = call.argument<String>("fileName") ?: "wallora.jpg"
                        val mimeType = call.argument<String>("mimeType") ?: "image/jpeg"
                        if (bytes == null || bytes.isEmpty()) {
                            result.error("BAD_ARGS", "缺少图片数据", null)
                        } else {
                            saveToGallery(bytes, fileName, mimeType)
                            result.success(null)
                        }
                    }
                    "setWallpaper" -> {
                        val bytes = call.argument<ByteArray>("bytes")
                        val target = call.argument<String>("target") ?: "both"
                        if (bytes == null || bytes.isEmpty()) {
                            result.error("BAD_ARGS", "缺少图片数据", null)
                        } else {
                            setWallpaper(bytes, target)
                            result.success(null)
                        }
                    }
                    "pickImage" -> {
                        val maxSize = call.argument<Int>("maxSize") ?: 2048
                        if (pendingPickResult != null) {
                            result.error("BUSY", "已有正在进行的图片选择", null)
                        } else {
                            pickImage(result, maxSize)
                        }
                    }
                    "deleteFile" -> {
                        val path = call.argument<String>("path") ?: ""
                        result.success(deleteStoredFile(path))
                    }
                    "getCacheDir" -> {
                        result.success(cacheDir.absolutePath)
                    }
                    "cacheSize" -> {
                        result.success(dirSize(cacheDir) + dirSize(externalCacheDir))
                    }
                    "clearCache" -> {
                        clearDir(cacheDir)
                        clearDir(externalCacheDir)
                        result.success(null)
                    }
                    "getAppInfo" -> {
                        val info = packageManager.getPackageInfo(packageName, 0)
                        val code = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                            info.longVersionCode
                        } else {
                            @Suppress("DEPRECATION")
                            info.versionCode.toLong()
                        }
                        result.success(mapOf(
                            "versionName" to (info.versionName ?: ""),
                            "versionCode" to code
                        ))
                    }
                    "downloadAndInstall" -> {
                        val url = call.argument<String>("url") ?: ""
                        val fileName = call.argument<String>("fileName") ?: "wallora-update.apk"
                        downloadAndInstall(url, fileName, result)
                    }
                    else -> result.notImplemented()
                }
            } catch (e: SecurityException) {
                result.error("PERMISSION_DENIED", "没有权限，请在系统设置中允许后重试", null)
            } catch (e: Exception) {
                result.error("NATIVE_ERROR", e.message ?: "系统操作失败", null)
            }
        }
    }

    private fun pickImage(result: MethodChannel.Result, maxSize: Int) {
        pendingPickResult = result
        pendingPickMaxSize = maxSize.coerceIn(512, 4096)
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "image/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(intent, REQUEST_PICK_IMAGE)
        } catch (e: Exception) {
            pendingPickResult = null
            result.error("NO_PICKER", "未找到可用的相册或文件选择器", null)
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_IMAGE) return
        val callback = pendingPickResult ?: return
        pendingPickResult = null
        val uri = data?.data
        if (resultCode != Activity.RESULT_OK || uri == null) {
            callback.success(null)
            return
        }
        try {
            callback.success(copyPickedImage(uri, pendingPickMaxSize))
        } catch (e: Exception) {
            callback.error("PICK_FAILED", e.message ?: "读取图片失败，请重试", null)
        }
    }

    /// 读取相册选中的图片，按最长边降采样后压缩为 JPEG 存入应用私有目录，返回绝对路径。
    private fun copyPickedImage(uri: Uri, maxSize: Int): String {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("无法识别图片格式")
        }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSize) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("图片解码失败")
        val dir = File(filesDir, "user_media")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, "img_${System.currentTimeMillis()}.jpg")
        try {
            FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
        } finally {
            bitmap.recycle()
        }
        return file.absolutePath
    }

    /// 仅允许删除应用私有目录（user_media）下的文件，避免误删系统文件。
    private fun deleteStoredFile(path: String): Boolean {
        if (path.isEmpty()) return false
        return try {
            val target = File(path).canonicalFile
            val base = File(filesDir, "user_media").canonicalFile
            if (!target.path.startsWith(base.path + File.separator)) return false
            if (target.exists()) target.delete() else true
        } catch (_: Exception) {
            false
        }
    }

    private fun dirSize(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        var total = 0L
        dir.walkTopDown().forEach { file ->
            if (file.isFile) total += file.length()
        }
        return total
    }

    private fun clearDir(dir: File?) {
        if (dir == null || !dir.exists()) return
        dir.listFiles()?.forEach { child -> runCatching { child.deleteRecursively() } }
    }

    /// 使用系统 DownloadManager 下载 APK，完成后调起系统安装器（同签名可覆盖升级并保留数据）。
    private fun downloadAndInstall(url: String, fileName: String, result: MethodChannel.Result) {
        if (url.isBlank()) {
            result.error("BAD_ARGS", "下载地址为空", null)
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            try {
                startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:$packageName")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                result.success("need_permission")
            } catch (e: Exception) {
                result.error("NO_INSTALL_PERMISSION", "请允许本应用安装未知应用后重试", null)
            }
            return
        }
        val safeName = fileName.replace(Regex("[^A-Za-z0-9._-]"), "_").ifBlank { "wallora-update.apk" }
        val target = File(getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "updates/$safeName")
        target.parentFile?.let { if (!it.exists()) it.mkdirs() }
        if (target.exists()) target.delete()

        unregisterDownloadReceiver()
        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L) ?: -1L
                if (id != downloadId) return
                val status = queryDownloadStatus(dm, id)
                unregisterDownloadReceiver()
                if (status == DownloadManager.STATUS_SUCCESSFUL) {
                    try {
                        installApk(target)
                    } catch (e: Exception) {
                        showToast("调起安装失败：${e.message ?: "未知错误"}")
                    }
                } else if (status == DownloadManager.STATUS_FAILED) {
                    showToast("新版本下载失败，请重试")
                }
            }
        }
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                registerReceiver(receiver, filter)
            }
            downloadReceiver = receiver
            val request = DownloadManager.Request(Uri.parse(url))
                .setTitle("Wallora 更新")
                .setDescription("正在下载新版本")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setMimeType("application/vnd.android.package-archive")
                .setDestinationInExternalFilesDir(applicationContext, Environment.DIRECTORY_DOWNLOADS, "updates/$safeName")
            downloadId = dm.enqueue(request)
            result.success("started")
        } catch (e: Exception) {
            unregisterDownloadReceiver()
            result.error("DOWNLOAD_FAILED", e.message ?: "无法开始下载更新包", null)
        }
    }

    private fun queryDownloadStatus(dm: DownloadManager, id: Long): Int {
        val cursor = dm.query(DownloadManager.Query().setFilterById(id)) ?: return DownloadManager.STATUS_FAILED
        cursor.use {
            if (it.moveToFirst()) {
                return it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            }
        }
        return DownloadManager.STATUS_FAILED
    }

    private fun installApk(file: File) {
        if (!file.exists()) throw IllegalStateException("安装包不存在")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:$packageName")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        val uri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            clipData = ClipData.newRawUri("apk", uri)
        }
        startActivity(intent)
    }

    private fun unregisterDownloadReceiver() {
        downloadReceiver?.let { runCatching { unregisterReceiver(it) } }
        downloadReceiver = null
    }

    private fun showToast(message: String) {
        Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
    }

    override fun onDestroy() {
        unregisterDownloadReceiver()
        super.onDestroy()
    }

    private fun saveToGallery(bytes: ByteArray, fileName: String, mimeType: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, mimeType)
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Wallora")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val resolver = contentResolver
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("无法创建相册文件")
            try {
                val output = resolver.openOutputStream(uri) ?: throw IllegalStateException("无法写入相册")
                output.use { it.write(bytes) }
                val done = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                resolver.update(uri, done, null, null)
            } catch (e: Exception) {
                resolver.delete(uri, null, null)
                throw e
            }
        } else {
            @Suppress("DEPRECATION")
            val dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES), "Wallora")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, fileName)
            FileOutputStream(file).use { it.write(bytes) }
            MediaScannerConnection.scanFile(applicationContext, arrayOf(file.absolutePath), arrayOf(mimeType), null)
        }
    }

    private fun setWallpaper(bytes: ByteArray, target: String) {
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
            ?: throw IllegalStateException("图片解码失败")
        val manager = WallpaperManager.getInstance(applicationContext)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                val flags = when (target) {
                    "home" -> WallpaperManager.FLAG_SYSTEM
                    "lock" -> WallpaperManager.FLAG_LOCK
                    else -> WallpaperManager.FLAG_SYSTEM or WallpaperManager.FLAG_LOCK
                }
                manager.setBitmap(bitmap, null, true, flags)
            } else {
                manager.setBitmap(bitmap)
            }
        } finally {
            bitmap.recycle()
        }
    }

    companion object {
        private const val REQUEST_PICK_IMAGE = 40601
    }
}
