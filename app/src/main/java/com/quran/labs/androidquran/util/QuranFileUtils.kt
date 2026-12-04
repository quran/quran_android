package com.quran.labs.androidquran.util

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapFactory.Options
import android.graphics.ImageDecoder
import android.os.Build
import android.os.Environment
import androidx.annotation.RequiresApi
import androidx.annotation.VisibleForTesting
import androidx.annotation.WorkerThread
import com.quran.data.core.QuranFileManager
import com.quran.data.model.audio.Qari
import com.quran.data.source.PageProvider
import com.quran.labs.androidquran.BuildConfig
import com.quran.labs.androidquran.common.Response
import com.quran.labs.androidquran.data.QuranDataProvider
import com.quran.mobile.di.qualifier.ApplicationContext
import dev.zacsweers.metro.Inject
import okhttp3.OkHttpClient
import okhttp3.Request.Builder
import okio.Buffer
import okio.ForwardingSource
import okio.Source
import okio.buffer
import okio.sink
import okio.source
import timber.log.Timber
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class QuranFileUtils @Inject constructor(
  @ApplicationContext context: Context,
  pageProvider: PageProvider,
  private val quranScreenInfo: QuranScreenInfo
): QuranFileManager, AudioFileUtils {
  // server urls
  private val imageBaseUrl: String = pageProvider.getImagesBaseUrl()
  private val imageZipBaseUrl: String = pageProvider.getImagesZipBaseUrl()
  private val patchBaseUrl: String = pageProvider.getPatchBaseUrl()
  private val databaseBaseUrl: String = pageProvider.getDatabasesBaseUrl()
  private val ayahInfoBaseUrl: String = pageProvider.getAyahInfoBaseUrl()

  // local paths
  private val databaseDirectory: String = pageProvider.getDatabaseDirectoryName()
  private val audioDirectory: String = pageProvider.getAudioDirectoryName()
  private val ayahInfoDirectory: String = pageProvider.getAyahInfoDirectoryName()
  private val imagesDirectory: String = pageProvider.getImagesDirectoryName()

  val ayahInfoDbHasGlyphData = pageProvider.ayahInfoDbHasGlyphData()

  private val appContext: Context = context.applicationContext
  override val gaplessDatabaseRootUrl: String = pageProvider.getAudioDatabasesBaseUrl()
  private val recitationPath = "recitation"
  private val cachedImagesBaseDir: File by lazy(LazyThreadSafetyMode.PUBLICATION) {
    File(File(appContext.filesDir, QURAN_BASE), imagesDirectory)
  }
  private val imagesDirCache = ConcurrentHashMap<String, File>(4)

  // check if the images with the given width param have a version
  // that we specify (ex if version is 3, check for a .v3 file).
  @WorkerThread
  override fun isVersion(widthParam: String, version: Int): Boolean {
    // version 1 or below are true as long as you have images
    return version <= 1 || hasVersionFile(widthParam, version)
  }

  private fun hasVersionFile(widthParam: String, version: Int): Boolean {
    val quranDirectory = getQuranImagesDirectory(widthParam)
    Timber.d(
        "isVersion: checking if version %d exists for width %s at %s",
        version, widthParam, quranDirectory
    )
    return try {
      File(quranDirectory, ".v$version").exists()
    } catch (e: Exception) {
      Timber.e(e, "isVersion: exception while checking version file")
      false
    }

    // check the version code
  }

  fun getPotentialFallbackDirectory(totalPages: Int): String? {
    val state = Environment.getExternalStorageState()
    if (state == Environment.MEDIA_MOUNTED) {
      if (haveAllImages("_1920", totalPages, false)) {
        return "1920"
      }
    }
    return null
  }

  override fun quranImagesDirectory(): File = getQuranImagesDirectory()
  override fun ayahInfoFileDirectory(): File {
    val base = quranAyahDatabaseDirectory
    return File(base, ayaPositionFileName)
  }

  @WorkerThread
  override fun removeFilesForWidth(width: Int, directoryLambda: ((String) -> String)) {
    QuranSettings.getInstance(appContext).clearVerifiedPagesSignature()
    val widthParam = "_$width"
    val quranDirectoryWithoutLambda = getQuranImagesDirectory(widthParam)
    val quranDirectory = directoryLambda(quranDirectoryWithoutLambda.absolutePath)
    val file = File(quranDirectory)
    if (file.exists()) {
      deleteFileOrDirectory(file)
      val ayahDatabaseDirectoryWithoutLambda = quranAyahDatabaseDirectory
      val ayahDatabaseDirectory = directoryLambda(ayahDatabaseDirectoryWithoutLambda.absolutePath)
      val ayahinfoFile = File(ayahDatabaseDirectory, "ayahinfo_$width.db")
      if (ayahinfoFile.exists()) {
        ayahinfoFile.delete()
      }
    }
  }

  @WorkerThread
  override fun writeVersionFile(widthParam: String, version: Int) {
    val quranDirectory = getQuranImagesDirectory(widthParam) ?: return
    File(quranDirectory, ".v$version").createNewFile()
  }

  @WorkerThread
  override fun writeNoMediaFileRelative(widthParam: String) {
    val quranDirectory = getQuranImagesDirectory(widthParam)
    writeNoMediaFile(quranDirectory)
  }

  fun haveAllImages(
    widthParam: String,
    totalPages: Int,
    makeDirectory: Boolean,
  ): Boolean {
    val quranDirectory = getQuranImagesDirectory(widthParam)
    Timber.d("haveAllImages: for width %s, directory is: %s", widthParam, quranDirectory)
    val settings = QuranSettings.getInstance(appContext)
    if (quranDirectory.isDirectory) {
      Timber.d("haveAllImages: media state is mounted and directory exists")
      if (settings.hasVerifiedAllPages(widthParam, totalPages) &&
        hasSamplePages(quranDirectory, totalPages)
      ) {
        return true
      }
      val fileList = quranDirectory.list()
      if (fileList == null) {
        Timber.d("haveAllImages: null fileList, checking page by page...")
        for (i in 1..totalPages) {
          val name = getPageFileName(i)
          if (!File(quranDirectory, name).exists() && !File(quranDirectory, i.toString()).exists()) {
            Timber.d("haveAllImages: couldn't find page %d", i)
            settings.clearVerifiedPagesSignature()
            return false
          }
        }
      } else if (fileList.size < totalPages) {
        // ideally, we should loop for each page and ensure
        // all pages are there, but this will do for now.
        Timber.d("haveAllImages: found %d files instead of 604.", fileList.size)
        settings.clearVerifiedPagesSignature()
        return false
      }
      settings.setVerifiedAllPages(widthParam, totalPages)
      return true
    } else {
      settings.clearVerifiedPagesSignature()
      Timber.d(
        "haveAllImages: couldn't find the directory, so %s",
        if (makeDirectory) "making it instead." else "doing nothing."
      )
      if (makeDirectory) {
        makeQuranImagesDirectory(widthParam)
      }
    }
    return false
  }

  private fun hasSamplePages(quranDirectory: File, totalPages: Int): Boolean {
    val midPage = (totalPages / 2).coerceAtLeast(1)
    return pageExistsInDirectory(quranDirectory, 1) &&
      pageExistsInDirectory(quranDirectory, midPage) &&
      pageExistsInDirectory(quranDirectory, totalPages)
  }

  private fun pageExistsInDirectory(quranDirectory: File, page: Int): Boolean {
    val name = getPageFileName(page)
    return File(quranDirectory, name).exists() || File(quranDirectory, page.toString()).exists()
  }

  private val isSDCardMounted: Boolean
    get() {
      val state = Environment.getExternalStorageState()
      return state == Environment.MEDIA_MOUNTED
    }

  @JvmOverloads
  fun getImageFromSD(
    widthParam: String?,
    filename: String,
    maxTargetWidth: Int = 0
  ): Response {
    val location: File =
      widthParam?.let { getQuranImagesDirectory(it) }
          ?: getQuranImagesDirectory()
    val file = File(location, filename)
    val decoded = decodePageBitmapFromFile(file, maxTargetWidth)
    return decoded?.let { Response(it.bitmap, 0, it.sourceWidth, it.sourceHeight) }
      ?: Response(Response.ERROR_FILE_NOT_FOUND)
  }

  internal fun hasPageImageOnDisk(widthParam: String, filename: String): Boolean {
    return File(getQuranImagesDirectory(widthParam), filename).isFile
  }

  private fun writeNoMediaFile(parentDir: File): Boolean {
    val f = File(parentDir, ".nomedia")
    return if (f.exists()) {
      true
    } else try {
      f.createNewFile()
    } catch (e: IOException) {
      false
    }
  }

  fun makeQuranImagesDirectory(widthParam: String): Boolean {
    val directory = getQuranImagesDirectory(widthParam)
    return if (directory.exists() && directory.isDirectory) {
      writeNoMediaFile(directory)
    } else {
      directory.mkdirs() && writeNoMediaFile(directory)
    }
  }

  private fun makeDirectory(path: String?): Boolean {
    if (path == null) { return false }
    val directory = File(path)
    return makeDirectory(directory)
  }

  private fun makeDirectory(directory: File): Boolean {
    return directory.exists() && directory.isDirectory || directory.mkdirs()
  }

  @WorkerThread
  override fun copyFromAssetsRelative(assetsPath: String, filename: String, destination: String) {
    val actualDestination = File(quranInternalBaseDirectory, destination)
    copyFromAssetsRelative(assetsPath, filename, actualDestination)
  }

  @WorkerThread
  override fun copyFromAssetsRelative(assetsPath: String, filename: String, destination: File) {
    if (!destination.exists()) {
      if (destination.absolutePath.endsWith(filename)) {
        destination.parentFile?.mkdirs()
      } else {
        destination.mkdirs()
      }
    }
    copyFromAssets(assetsPath, filename, destination)
  }


  override fun copyFromAssetsRelativeRecursive(
    assetsPath: String,
    directory: String,
    destination: String
  ) {
    val destinationPath = File(quranInternalBaseDirectory, destination)
    val directoryDestinationPath = File(destinationPath, directory)
    if (!directoryDestinationPath.exists()) {
      directoryDestinationPath.mkdirs()
    }

    val assets = appContext.assets
    val files = assets.list(assetsPath) ?: emptyArray()
    val destinationDirectory = "$destination${File.separator}$directory"
    files.forEach {
      val path = "$assetsPath${File.separator}$it"
      if (assets.list(path)?.isNotEmpty() == true) {
        copyFromAssetsRelativeRecursive(path, it, destinationDirectory)
      } else {
        copyFromAssetsRelative(path, it, destinationDirectory)
      }
    }
  }

  @WorkerThread
  override fun removeOldArabicDatabase(): Boolean {
    val databaseQuranArabicDatabase = File(
      getQuranDatabaseDirectory(),
      QuranDataProvider.QURAN_ARABIC_DATABASE
    )

    return if (databaseQuranArabicDatabase.exists()) {
      databaseQuranArabicDatabase.delete()
    } else true
  }

  @WorkerThread
  private fun copyFromAssets(assetsPath: String, filename: String, destination: File) {
    val assets = appContext.assets
    assets.open(assetsPath)
        .source()
        .use { source ->
          File(destination, filename).sink()
              .buffer()
              .use { destination -> destination.writeAll(source) }
        }

    if (filename.endsWith(".zip")) {
      val zipFile = File(destination, filename)
      ZipUtils.unzipFile(zipFile, destination, filename, null)
      // delete the zip file, since there's no need to have it twice
      zipFile.delete()
    }
  }

  @JvmOverloads
  fun getImageFromWeb(
    okHttpClient: OkHttpClient,
    context: Context,
    widthParam: String,
    filename: String,
    maxTargetWidth: Int = 0
  ): Response {
    return getImageFromWeb(okHttpClient, context, widthParam, filename, false, maxTargetWidth)
  }

  private fun getImageFromWeb(
    okHttpClient: OkHttpClient,
    context: Context,
    widthParam: String,
    filename: String,
    isRetry: Boolean,
    maxTargetWidth: Int
  ): Response {
    val base = imageBaseUrl
    val urlString = (base + "width" + widthParam + File.separator + filename)
    Timber.d("want to download: %s", urlString)
    val request = Builder()
        .url(urlString)
        .build()
    val call = okHttpClient.newCall(request)
    var tempFile: File? = null
    try {
      call.execute().use { response ->
        if (response.isSuccessful) {
          val exceptionCatchingSource =
            ExceptionCatchingSource(response.body.source())
          val bufferedSource = exceptionCatchingSource.buffer()
          if (makeQuranImagesDirectory(widthParam)) {
            val path = getQuranImagesDirectory(widthParam)
            val resultPath = File(path, filename)
            val tmpPrefix = if (filename.length >= 3) "$filename." else "tmp_$filename."
            val tmp = File.createTempFile(tmpPrefix, ".tmp", path)
            tempFile = tmp
            tmp.sink().buffer().use { sink ->
              sink.writeAll(bufferedSource)
            }
            exceptionCatchingSource.throwIfCaught()

            if (resultPath.exists()) {
              resultPath.delete()
            }
            val saved = tmp.renameTo(resultPath) || copyFileAndDelete(tmp, resultPath)
            val decoded = if (saved) {
              decodePageBitmapFromFile(resultPath, maxTargetWidth)
            } else {
              decodePageBitmapFromFile(tmp, maxTargetWidth).also {
                tmp.delete()
              }
            }
            if (decoded != null) {
              val warning = if (saved) 0 else Response.WARN_COULD_NOT_SAVE_FILE
              return Response(decoded.bitmap, warning, decoded.sourceWidth, decoded.sourceHeight)
            } else if (saved) {
              resultPath.delete()
            }
          } else {
            val bitmap = decodeBitmapStream(bufferedSource.inputStream())
            exceptionCatchingSource.throwIfCaught()
            if (bitmap != null) {
              return Response(bitmap, Response.WARN_SD_CARD_NOT_FOUND)
            }
          }
        }
      }
    } catch (_: InterruptedException) {
      // do nothing, this is expected if the job is canceled
    } catch (ioe: IOException) {
      Timber.e(ioe, "exception downloading file")
    } finally {
      tempFile?.let {
        if (it.exists()) {
          it.delete()
        }
      }
    }
    return if (isRetry) Response(
        Response.ERROR_DOWNLOADING_ERROR
    ) else getImageFromWeb(okHttpClient, context, widthParam, filename, true, maxTargetWidth)
  }

  private fun decodeBitmapStream(`is`: InputStream): Bitmap? {
    return BitmapFactory.decodeStream(`is`, null, Options())
  }

  private fun decodePageBitmapFromFile(file: File, maxTargetWidth: Int = 0): DecodedPageBitmap? {
    if (!file.exists()) {
      return null
    }
    val effectiveTargetWidth = if (maxTargetWidth > 0) {
      maxTargetWidth
    } else {
      appContext.resources.displayMetrics.widthPixels
    }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && !isRobolectricRuntime()) {
      try {
        return decodePageBitmapHardware(file, effectiveTargetWidth)
      } catch (_: UnsupportedOperationException) {
        // Fall back to software decoding on devices/environments without hardware decoder support.
      } catch (_: IllegalStateException) {
        // Fall back to software decoding if hardware allocation is unavailable.
      } catch (ioe: IOException) {
        Timber.w(ioe, "ImageDecoder failed to decode %s", file.name)
        return null
      }
    }
    return decodePageBitmapSoftware(file, effectiveTargetWidth)
  }

  @RequiresApi(Build.VERSION_CODES.P)
  private fun decodePageBitmapHardware(file: File, maxTargetWidth: Int): DecodedPageBitmap {
    var sourceWidth = 0
    var sourceHeight = 0
    val source = ImageDecoder.createSource(file)
    val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
      sourceWidth = info.size.width
      sourceHeight = info.size.height
      decoder.allocator = ImageDecoder.ALLOCATOR_HARDWARE
      val targetDims = computeTargetDecodeDimensions(sourceWidth, sourceHeight, maxTargetWidth)
      if (targetDims != null) {
        decoder.setTargetSize(targetDims.first, targetDims.second)
      }
    }
    return DecodedPageBitmap(bitmap, sourceWidth, sourceHeight)
  }

  @VisibleForTesting
  internal fun decodePageBitmapSoftware(file: File, maxTargetWidth: Int): DecodedPageBitmap? {
    val boundsOptions = Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(file.absolutePath, boundsOptions)
    val sourceWidth = boundsOptions.outWidth
    val sourceHeight = boundsOptions.outHeight
    if (sourceWidth <= 0 || sourceHeight <= 0) {
      return null
    }

    val decodeOptions = Options().apply {
      if (maxTargetWidth in 1 until sourceWidth) {
        inScaled = true
        inDensity = sourceWidth
        inTargetDensity = maxTargetWidth
      }
    }
    val bitmap = BitmapFactory.decodeFile(file.absolutePath, decodeOptions) ?: return null
    if (decodeOptions.inScaled) {
      bitmap.density = Bitmap.DENSITY_NONE
    }
    if (!isRobolectricRuntime()) {
      bitmap.prepareToDraw()
    }
    return DecodedPageBitmap(bitmap, sourceWidth, sourceHeight)
  }

  private fun isRobolectricRuntime(): Boolean = IS_ROBOLECTRIC

  internal data class DecodedPageBitmap(
    val bitmap: Bitmap,
    val sourceWidth: Int,
    val sourceHeight: Int
  )

  private fun copyFileAndDelete(sourceFile: File, destinationFile: File): Boolean {
    return try {
      sourceFile.source().use { source ->
        destinationFile.sink().buffer().use { sink ->
          sink.writeAll(source)
        }
      }
      sourceFile.delete()
      true
    } catch (_: IOException) {
      false
    }
  }

  private val quranInternalBaseDirectory: File
    get() = File(appContext.filesDir, QURAN_BASE)

  val quranBaseDirectory: String?
    get() = getQuranBaseDirectory(appContext)

  val quranInternalStorage: File
    get() = quranInternalBaseDirectory

  fun getQuranBaseDirectory(context: Context): String? {
    var basePath = QuranSettings.getInstance(context).appCustomLocation
    if (basePath != appContext.filesDir.absolutePath && !isSDCardMounted) {
      // if our best guess suggests that we won't have access to the data due to the sdcard not
      // being mounted, then set the base path to null for now.
      if (basePath == null || basePath == Environment.getExternalStorageDirectory().absolutePath ||
          basePath.contains(BuildConfig.APPLICATION_ID) &&
          context.getExternalFilesDir(null) == null) {
        basePath = null
      }
    }

    if (basePath != null) {
      if (!basePath.endsWith(File.separator)) {
        basePath += File.separator
      }
      return basePath + QURAN_BASE
    }
    return null
  }

  /**
   * Returns the app used space in megabytes
   */
  fun getAppUsedSpace(context: Context): Int {
    val baseDirectory = getQuranBaseDirectory(context) ?: return -1
    val base = File(baseDirectory)
    val files = ArrayList<File>()
    files.add(base)
    var size: Long = 0
    while (files.isNotEmpty()) {
      val f = files.removeAt(0)
      if (f.isDirectory) {
        val subFiles = f.listFiles()
        if (subFiles != null) {
          Collections.addAll(files, *subFiles)
        }
      } else {
        size += f.length()
      }
    }
    return (size / (1024 * 1024).toLong()).toInt()
  }

  fun getQuranDatabaseDirectory(): File {
    val base = quranInternalBaseDirectory
    return File(base, databaseDirectory)
  }

  override val quranAyahDatabaseDirectory: File
    get() = File(quranInternalBaseDirectory, ayahInfoDirectory)

  override fun audioFileDirectory(): String? = getQuranAudioDirectory(appContext)

  override fun databaseDirectory(): File = getQuranDatabaseDirectory()

  fun getQuranAudioDirectory(context: Context): String? {
    val path = getQuranBaseDirectory(context)?.let { it + audioDirectory } ?: return null
    val dir = File(path)
    if (!dir.exists() && !dir.mkdirs()) {
      return null
    }
    writeNoMediaFile(dir)
    return path + File.separator
  }

  override fun urlForDatabase(qari: Qari): String {
    return gaplessDatabaseRootUrl + qari.databaseName + AudioUtils.ZIP_EXTENSION
  }

  fun getQuranImagesBaseDirectory(): File {
    return cachedImagesBaseDir
  }

  private fun getQuranImagesDirectory(): File {
    return getQuranImagesDirectory(quranScreenInfo.widthParam)
  }

  fun getQuranImagesDirectory(
    widthParam: String
  ): File {
    return imagesDirCache.getOrPut(widthParam) {
      File(cachedImagesBaseDir, "width$widthParam")
    }
  }

  private fun recitationsDirectory(): String {
    val baseDir = getQuranBaseDirectory(appContext)?.let(::File) ?: quranInternalBaseDirectory
    val recitationDirectory = File(baseDir, recitationPath).absolutePath + File.separator
    makeDirectory(recitationDirectory)
    return recitationDirectory
  }

  override fun recitationSessionsDirectory(): String {
    val sessionsDirectory = recitationsDirectory() + "sessions/"
    makeDirectory(sessionsDirectory)
    return sessionsDirectory
  }

  override fun recitationRecordingsDirectory(): String {
    val recordingsDirectory = recitationsDirectory() + "recordings/"
    makeDirectory(recordingsDirectory)
    return recordingsDirectory
  }

  val zipFileUrl: String
    get() = getZipFileUrl(quranScreenInfo.widthParam)

  fun getZipFileUrl(widthParam: String): String {
    var url = imageZipBaseUrl
    url += "images$widthParam.zip"
    return url
  }

  fun getPatchFileUrl(
    widthParam: String,
    toVersion: Int
  ): String {
    return patchBaseUrl + toVersion + "/patch" +
        widthParam + "_v" + toVersion + ".zip"
  }

  private val ayaPositionFileName: String
    get() = getAyaPositionFileName(quranScreenInfo.widthParam)

  fun getAyaPositionFileName(widthParam: String): String {
    return "ayahinfo$widthParam.db"
  }

  override val ayaPositionFileUrl: String
    get() = getAyaPositionFileUrl(quranScreenInfo.widthParam)

  fun getAyaPositionFileUrl(widthParam: String): String {
    return ayahInfoBaseUrl + "ayahinfo" + widthParam + ".zip"
  }

  override fun haveAyaPositionFile(): Boolean {
    val base = quranAyahDatabaseDirectory
    val filename = ayaPositionFileName
    return File(base, filename).exists()
  }

  fun hasTranslation(fileName: String): Boolean {
    val path = getQuranDatabaseDirectory()
    return File(path, fileName)
      .exists()
  }

  @WorkerThread
  override fun hasArabicSearchDatabase(): Boolean {
    if (hasTranslation(QuranDataProvider.QURAN_ARABIC_DATABASE)) {
      return true
    } else if (databaseDirectory != ayahInfoDirectory) {
      // non-hafs flavors copy their ayahinfo and arabic search database in a subdirectory,
      // so we copy back the arabic database into the translations directory where it can
      // be shared across all flavors of quran android
      val ayahInfoFile = File(
          quranAyahDatabaseDirectory,
          QuranDataProvider.QURAN_ARABIC_DATABASE
      )
      val base = getQuranDatabaseDirectory()
      if (ayahInfoFile.exists()) {
        val translationsFile =
          File(base, QuranDataProvider.QURAN_ARABIC_DATABASE)
        if (base.exists() || base.mkdirs()) {
          try {
            copyFile(ayahInfoFile, translationsFile)
            return true
          } catch (ioe: IOException) {
            if (!translationsFile.delete()) {
              Timber.e("Error deleting translations file")
            }
          }
        }
      }
    }
    return false
  }

  val arabicSearchDatabaseUrl: String
    get() = databaseBaseUrl + QuranDataProvider.QURAN_ARABIC_DATABASE + ".zip"

  fun moveAppFiles(context: Context, newLocation: String): Boolean {
    if (QuranSettings.getInstance(context).appCustomLocation == newLocation) {
      return true
    }
    val baseDir = getQuranBaseDirectory(context) ?: return false
    val currentDirectory = File(baseDir)
    val newDirectory = File(newLocation, QURAN_BASE)
    if (!currentDirectory.exists()) {
      // No files to copy, so change the app directory directly
      return true
    } else if (newDirectory.exists() || newDirectory.mkdirs()) {
      try {
        // if we're copying to filesDir, copy everything - theoretically, due to upgrade
        // happening first, this should only be audio files, but in rare cases (ex upgrading
        // from a very old app version), it could actually be everything.
        if (newLocation == appContext.filesDir.absolutePath) {
          copyFileOrDirectory(currentDirectory, newDirectory)
          try {
            Timber.d("Removing $currentDirectory due to move to $newDirectory")
            deleteFileOrDirectory(currentDirectory)
          } catch (e: IOException) {
            // swallow silently
            Timber.e(e, "warning while deleting app files")
          }
          return true
        } else {
          // if we're copying to a custom location, only copy the audio files (and recitations)
          val directories = listOf(audioDirectory, recitationPath)
          for (dir in directories) {
            val currentDir = File(currentDirectory, dir)
            val newDir = File(newDirectory, dir)
            if (currentDir.exists()) {
              copyFileOrDirectory(currentDir, newDir)
              try {
                deleteFileOrDirectory(currentDir)
              } catch (e: IOException) {
                // swallow silently
                Timber.e(e, "warning while deleting app files")
              }
            }
          }
          return true
        }
      } catch (e: IOException) {
        Timber.e(e, "error moving app files")
      }
    }
    return false
  }

  override fun upgradeNonAudioFiles(portraitWidth: String, landscapeWidth: String, totalPages: Int): Boolean {
    val baseDirectory = quranBaseDirectory
    val quranFilesDir = baseDirectory?.let { File(baseDirectory).canonicalPath }
    val internalFilesDir = appContext.filesDir.canonicalPath

    // only do the copy if the base directory is not null, and the base directory is
    // not already the same as the internal directory.
    if (baseDirectory != null && quranFilesDir?.startsWith(internalFilesDir + File.separator) == false) {
      val directories = if (imagesDirectory.isEmpty()) {
        mapOf(
          "width" + quranScreenInfo.widthParam to getQuranImagesDirectory(),
          databaseDirectory to getQuranDatabaseDirectory(),
          ayahInfoDirectory to quranAyahDatabaseDirectory
        )
      } else {
        mapOf(
          imagesDirectory to getQuranImagesBaseDirectory(),
          databaseDirectory to getQuranDatabaseDirectory()
        )
      }

      for ((dirName, dir) in directories) {
        val oldDir = File(baseDirectory, dirName)
        if (oldDir.exists()) {
          try {
            copyFileOrDirectory(oldDir, dir)
            deleteFileOrDirectory(oldDir)
          } catch (e: IOException) {
            Timber.e(e, "error upgrading non-audio files")
          }
        }
      }
    }
    return haveAllImages(portraitWidth, totalPages, true) &&
        (portraitWidth == landscapeWidth || haveAllImages(landscapeWidth, totalPages, true))
  }

  private fun deleteFileOrDirectory(file: File) {
    if (file.isDirectory) {
      val subFiles = file.listFiles()
      // subFiles is null on some devices, despite this being a directory
      val length = subFiles?.size ?: 0
      for (i in 0 until length) {
        val sf = subFiles!![i]
        if (sf.isFile) {
          if (!sf.delete()) {
            Timber.e("Error deleting %s", sf.path)
          }
        } else {
          deleteFileOrDirectory(sf)
        }
      }
    }
    if (!file.delete()) {
      Timber.e("Error deleting %s", file.path)
    }
  }

  private fun copyFileOrDirectory(source: File, destination: File) {
    if (source.isDirectory) {
      if (!destination.exists() && !destination.mkdirs()) {
        return
      }

      val files = source.listFiles() ?: throw IOException("null listFiles() output...")
      for (f in files) {
        copyFileOrDirectory(f, File(destination, f.name))
      }
    } else {
      copyFile(source, destination)
    }
  }

  private fun copyFile(source: File, destination: File) {
    destination.sink().buffer().use { sink ->
      source.source().use { source -> sink.writeAll(source) }
    }
  }

  // taken from Picasso's BitmapUtils class
  // also Glide's ExceptionHandlingInputSource
  internal class ExceptionCatchingSource(delegate: Source) : ForwardingSource(delegate) {
    var ioException: IOException? = null
    @Throws(IOException::class)
    override fun read(sink: Buffer, byteCount: Long): Long {
      return try {
        super.read(sink, byteCount)
      } catch (ioe: IOException) {
        ioException = ioe
        throw ioException!!
      }
    }

    @Throws(IOException::class)
    fun throwIfCaught() {
      if (ioException != null) {
        throw ioException as IOException
      }
    }
  }

  companion object {
    private const val QURAN_BASE = "quran_android/"
    private val IS_ROBOLECTRIC: Boolean =
      "robolectric".equals(Build.FINGERPRINT, ignoreCase = true)

    @JvmStatic fun getPageFileName(p: Int): String {
      return when {
        p in 1..9 -> "page00$p.png"
        p in 10..99 -> "page0$p.png"
        p in 100..999 -> "page$p.png"
        else -> String.format(Locale.US, "page%03d.png", p)
      }
    }

    /**
     * Computes viewport-matched decode dimensions when the source image exceeds [maxTargetWidth].
     * Returns `null` when no downscaling is needed (e.g. landscape or high-resolution screens),
     * guaranteeing images are never upscaled.
     */
    @VisibleForTesting
    internal fun computeTargetDecodeDimensions(
      sourceWidth: Int,
      sourceHeight: Int,
      maxTargetWidth: Int
    ): Pair<Int, Int>? {
      if (sourceWidth <= 0 || sourceHeight <= 0 || maxTargetWidth !in 1 until sourceWidth) {
        return null
      }
      val targetHeight = ((sourceHeight.toLong() * maxTargetWidth + sourceWidth / 2) / sourceWidth)
        .toInt()
        .coerceAtLeast(1)
      return maxTargetWidth to targetHeight
    }
  }
}
