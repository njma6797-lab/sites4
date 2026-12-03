package com.naba.data.di

import android.content.Context
import com.naba.data.apk.RealApkAnalyzer
import com.naba.data.apk.RealApkBuilder
import com.naba.data.local.*
import com.naba.data.remote.OptionalFirebaseService
import com.naba.data.repository.*
import com.naba.domain.model.PatchType
import com.naba.domain.model.StoreCategory
import com.naba.domain.model.UserRole
import com.naba.domain.repository.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class NabaContainer(context: Context) {
  private val appContext = context.applicationContext
  private val database = NabaDatabase.getInstance(appContext)
  private val dao = database.dao()
  private val settingsStore = AppSettingsDataStore(appContext)
  private val analyzer = RealApkAnalyzer(appContext)
  private val builder = RealApkBuilder(appContext)
  private val firebaseService = OptionalFirebaseService(appContext)

  val analyzerRepository: AppAnalyzerRepository = AppAnalyzerRepositoryImpl(analyzer, dao)
  val patchRepository: PatchRepository = PatchRepositoryImpl(appContext, dao, builder, settingsStore)
  val customizerRepository: ApkCustomizerRepository = ApkCustomizerRepositoryImpl(builder, patchRepository, dao)
  val storeRepository: StoreRepository = StoreRepositoryImpl(appContext, dao, builder, firebaseService)
  val settingsRepository: SettingsRepository = SettingsRepositoryImpl(dao, settingsStore, analyzer, firebaseService)
  val authRepository: AuthRepository = AuthRepositoryImpl(dao, settingsStore, firebaseService)

  private val initScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  init {
    initScope.launch {
      seedInitialDataIfEmpty()
      (settingsRepository as SettingsRepositoryImpl).refreshInstalledCount()
    }
  }

  suspend fun seedInitialDataIfEmpty() {
    if (dao.observePatchPacks().first().isEmpty()) {
      dao.insertPatchPacks(
        listOf(
          PatchPackEntity(
            id = "core-pack",
            nameEn = "NABA Core Identity & Icon Pack",
            nameAr = "حزمة الهوية والأيقونات الأساسية",
            version = "2.4.0",
            patchCount = 4,
            sizeKb = 420,
            isInstalled = true,
            changelog = "Includes AXML manifest label rewriting, adaptive density PNG scaling, and v1/v2 re-signing."
          ),
          PatchPackEntity(
            id = "dev-test-pack",
            nameEn = "Developer Billing & QA Test Pack",
            nameAr = "حزمة إعدادات الاختبار والتراخيص",
            version = "1.8.2",
            patchCount = 2,
            sizeKb = 285,
            isInstalled = true,
            changelog = "Adds developer-owned test environment config and Play Billing License Tester telemetry."
          ),
          PatchPackEntity(
            id = "compat-pack",
            nameEn = "Android 15/16 Edge Compatibility Pack",
            nameAr = "حزمة توافق أندرويد 15 و 16",
            version = "3.0.1",
            patchCount = 2,
            sizeKb = 512,
            isInstalled = false,
            changelog = "Optional downloadable pack for targetSdk compatibility alignment and visual asset tuning."
          )
        )
      )
    }

    if (dao.observePatches().first().isEmpty()) {
      dao.insertPatches(
        listOf(
          PatchDefinitionEntity(
            id = "patch_rename_label",
            titleEn = "Custom App Name Rewriter",
            titleAr = "تغيير اسم التطبيق في Manifest",
            descriptionEn = "Rewrites <application android:label> in AndroidManifest.xml AXML string pool.",
            descriptionAr = "تعديل اسم التطبيق داخل ملف AndroidManifest.xml ليظهر في اللانشر والـ APK.",
            typeName = PatchType.RENAME_APP.name,
            targetMinSdk = 24,
            packId = "core-pack",
            version = "2.4.0",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = false
          ),
          PatchDefinitionEntity(
            id = "patch_icon_swap",
            titleEn = "Multi-Density Launcher Icon Injector",
            titleAr = "استبدال أيقونة التطبيق لجميع المقاسات",
            descriptionEn = "Scales and injects launcher icon PNGs across mdpi through xxxhdpi.",
            descriptionAr = "تحجيم وحقن الأيقونة الجديدة لجميع كثافات الشاشة (mdpi إلى xxxhdpi).",
            typeName = PatchType.CHANGE_ICON.name,
            targetMinSdk = 24,
            packId = "core-pack",
            version = "2.4.0",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = false
          ),
          PatchDefinitionEntity(
            id = "patch_visual_resources",
            titleEn = "Visual Resource & Theme Alignment",
            titleAr = "تحسين الموارد المرئية والمظهر",
            descriptionEn = "Optimizes visual drawable assets and rebuilds signed APK archive.",
            descriptionAr = "تحديث الموارد المرئية وإعادة بناء حزمة APK موقعة رقمياً.",
            typeName = PatchType.VISUAL_RESOURCES.name,
            targetMinSdk = 24,
            packId = "core-pack",
            version = "2.4.0",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = false
          ),
          PatchDefinitionEntity(
            id = "patch_owned_ui",
            titleEn = "Owned App Branding Studio Preset",
            titleAr = "تخصيص واجهة التطبيقات المملوكة",
            descriptionEn = "Applies custom white-label branding for developer-owned applications.",
            descriptionAr = "تخصيص الهوية والعلامة التجارية للتطبيقات المملوكة للمطور.",
            typeName = PatchType.OWNED_UI_CUSTOMIZATION.name,
            targetMinSdk = 24,
            packId = "core-pack",
            version = "2.4.0",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = true
          ),
          PatchDefinitionEntity(
            id = "patch_app_settings",
            titleEn = "App Configuration Profile Export",
            titleAr = "تصدير إعدادات التطبيق الآمنة",
            descriptionEn = "Packages modified app settings into a verified v1+v2 signed APK.",
            descriptionAr = "حفظ إعدادات التطبيق وتصدير نسخة موقعة وقابلة للتحقق.",
            typeName = PatchType.APP_SETTINGS.name,
            targetMinSdk = 24,
            packId = "dev-test-pack",
            version = "1.8.2",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = false
          ),
          PatchDefinitionEntity(
            id = "patch_test_config",
            titleEn = "Play Billing QA Sandbox Profile",
            titleAr = "إعدادات اختبار المشتريات للمطورين",
            descriptionEn = "Prepares developer-owned builds for Play Console License Tester verification.",
            descriptionAr = "تهيئة تطبيق المطور لاختبارات Google Play Billing License Testers.",
            typeName = PatchType.TEST_CONFIGURATION.name,
            targetMinSdk = 24,
            packId = "dev-test-pack",
            version = "1.8.2",
            isDownloaded = true,
            isEnabled = true,
            requiresDeveloperOwnership = true
          ),
          PatchDefinitionEntity(
            id = "patch_compat_sdk",
            titleEn = "Android 16 ZIP & 4-Byte Alignment Fix",
            titleAr = "إصلاح توافق أندرويد 16 ومحاذاة ZIP",
            descriptionEn = "Re-packs APK entries with clean v2 signing block and archive validation.",
            descriptionAr = "إعادة بناء الـ APK بكتلة توقيع v2 متوافقة مع إصدارات أندرويد الحديثة.",
            typeName = PatchType.COMPATIBILITY_FIX.name,
            targetMinSdk = 24,
            packId = "compat-pack",
            version = "3.0.1",
            isDownloaded = false,
            isEnabled = true,
            requiresDeveloperOwnership = false
          )
        )
      )
    }

    if (dao.observeStoreApps().first().isEmpty()) {
      dao.insertStoreApps(
        listOf(
          StoreAppEntity(
            id = "naba_cyber_bench",
            name = "NABA Benchmark Suite",
            packageName = "com.naba.store.benchmark",
            developerName = "NABA Labs",
            versionName = "2.1.0",
            versionCode = 21,
            sizeBytes = 6_400_000L,
            categoryName = StoreCategory.APPS.name,
            isCustomized = false,
            description = "Hardware & DEX bytecode diagnostic utility designed for testing APK integrity and signature verification.",
            changelog = "v2.1.0: Added APK Signature Scheme v2 inspector and Android 16 ABI check.",
            downloadCount = 1420,
            rating = 4.9f,
            apkLocalPath = null,
            iconPath = null,
            screenshotPathsJoined = "",
            isDownloaded = false,
            hasUpdateAvailable = false,
            latestRemoteVersion = null,
            updatedAt = System.currentTimeMillis()
          ),
          StoreAppEntity(
            id = "naba_gaming_edition",
            name = "NABA GAMING Arena",
            packageName = "com.naba.store.gaming",
            developerName = "NABA Studio Custom",
            versionName = "3.4.0",
            versionCode = 34,
            sizeBytes = 8_250_000L,
            categoryName = StoreCategory.GAMES.name,
            isCustomized = true,
            description = "Customized high-contrast dark gaming launcher showcase featuring custom NABA crimson branding and icon pack.",
            changelog = "v3.4.0: New adaptive titanium emblem and 120Hz frame-pacing HUD.",
            downloadCount = 3190,
            rating = 4.8f,
            apkLocalPath = null,
            iconPath = null,
            screenshotPathsJoined = "",
            isDownloaded = false,
            hasUpdateAvailable = true,
            latestRemoteVersion = "3.5.0",
            updatedAt = System.currentTimeMillis() - 3600_000L
          ),
          StoreAppEntity(
            id = "naba_billing_sandbox",
            name = "Play Billing QA Sandbox",
            packageName = "com.naba.store.billingsandbox",
            developerName = "NABA Dev Tools",
            versionName = "1.5.2",
            versionCode = 15,
            sizeBytes = 4_900_000L,
            categoryName = StoreCategory.CUSTOMIZED.name,
            isCustomized = true,
            description = "Reference developer test companion for validating Google Play BillingClient purchase flows and License Tester responses.",
            changelog = "v1.5.2: Added RTDN expiry simulation diagnostics and ProductDetails inspector.",
            downloadCount = 980,
            rating = 4.7f,
            apkLocalPath = null,
            iconPath = null,
            screenshotPathsJoined = "",
            isDownloaded = false,
            hasUpdateAvailable = false,
            latestRemoteVersion = null,
            updatedAt = System.currentTimeMillis() - 7200_000L
          )
        )
      )
    }

    if (dao.observeUsers().first().isEmpty()) {
      dao.insertUser(
        StoreUserEntity(
          uid = "local_guest",
          displayName = "Standard User",
          email = "user@naba.local",
          roleName = UserRole.USER.name,
          isCloudAuthenticated = false,
          createdAt = System.currentTimeMillis()
        )
      )
    }
  }
}
