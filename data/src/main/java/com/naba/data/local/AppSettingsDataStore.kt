package com.naba.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.naba.domain.model.AppLanguage
import com.naba.domain.model.AppSettings
import com.naba.domain.model.StoreCategory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.nabaDataStore: DataStore<Preferences> by preferencesDataStore(name = "naba_settings")

class AppSettingsDataStore(private val context: Context) {

  private object Keys {
    val LANGUAGE = stringPreferencesKey("language")
    val LIGHTING_3D = floatPreferencesKey("lighting_3d")
    val AUTO_BACKUP = booleanPreferencesKey("auto_backup")
    val BILLING_TEST_MODE = booleanPreferencesKey("billing_test_mode")
    val DISABLED_SECTIONS = stringSetPreferencesKey("disabled_sections")
    val LOCAL_OWNER_UNLOCKED = booleanPreferencesKey("local_owner_unlocked")
    val ACTIVE_USER_UID = stringPreferencesKey("active_user_uid")
  }

  val settingsFlow: Flow<AppSettings> = context.nabaDataStore.data.map { prefs ->
    val langCode = prefs[Keys.LANGUAGE] ?: AppLanguage.ARABIC.code
    val language = AppLanguage.entries.firstOrNull { it.code == langCode } ?: AppLanguage.ARABIC
    val disabled = prefs[Keys.DISABLED_SECTIONS].orEmpty()
    val activeSections = StoreCategory.entries.filter { it.name !in disabled }.toSet()

    AppSettings(
      language = language,
      lightingIntensity = prefs[Keys.LIGHTING_3D] ?: 0.85f,
      autoBackupBeforePatch = prefs[Keys.AUTO_BACKUP] ?: true,
      billingTestModeEnabled = prefs[Keys.BILLING_TEST_MODE] ?: true,
      activeStoreSections = activeSections
    )
  }

  val localOwnerUnlockedFlow: Flow<Boolean> = context.nabaDataStore.data.map { prefs ->
    prefs[Keys.LOCAL_OWNER_UNLOCKED] ?: false
  }

  suspend fun setLanguage(language: AppLanguage) {
    context.nabaDataStore.edit { it[Keys.LANGUAGE] = language.code }
  }

  suspend fun setLightingIntensity(intensity: Float) {
    context.nabaDataStore.edit { it[Keys.LIGHTING_3D] = intensity.coerceIn(0.15f, 1.2f) }
  }

  suspend fun setAutoBackup(enabled: Boolean) {
    context.nabaDataStore.edit { it[Keys.AUTO_BACKUP] = enabled }
  }

  suspend fun setBillingTestMode(enabled: Boolean) {
    context.nabaDataStore.edit { it[Keys.BILLING_TEST_MODE] = enabled }
  }

  suspend fun toggleStoreSection(category: StoreCategory, enabled: Boolean) {
    context.nabaDataStore.edit { prefs ->
      val current = prefs[Keys.DISABLED_SECTIONS].orEmpty().toMutableSet()
      if (enabled) current.remove(category.name) else current.add(category.name)
      prefs[Keys.DISABLED_SECTIONS] = current
    }
  }

  suspend fun setLocalOwnerUnlocked(unlocked: Boolean) {
    context.nabaDataStore.edit { it[Keys.LOCAL_OWNER_UNLOCKED] = unlocked }
  }
}
