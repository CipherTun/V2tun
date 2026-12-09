package io.surprise.vpn.data

import android.content.Context
import android.util.AtomicFile
import io.surprise.vpn.data.model.AppSettings
import io.surprise.vpn.data.model.VpnProfile
import io.surprise.vpn.data.model.VpnProtocol
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStreamWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class AppRepository private constructor(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences("v2tun_prefs", Context.MODE_PRIVATE)
    private val profileFile = File(appContext.filesDir, "profiles.json")
    private val transactionFile = File(appContext.filesDir, "repository-transaction.json")
    private val lock = Any()

    private val _profiles = MutableStateFlow(run { recoverPendingTransaction(); loadProfiles() })
    val profiles: StateFlow<List<VpnProfile>> = _profiles.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private val _selectedProfile = MutableStateFlow<VpnProfile?>(
        resolveSelected(_settings.value.lastProfileId, _profiles.value)
    )
    val selectedProfile: StateFlow<VpnProfile?> = _selectedProfile.asStateFlow()

    init {
        val storedId = _settings.value.lastProfileId
        val validId = _profiles.value.firstOrNull { it.id == storedId }?.id
            ?: _profiles.value.firstOrNull()?.id
        if (storedId != validId) updateSettings { it.copy(lastProfileId = validId) }
    }

    fun getProfile(id: String?): VpnProfile? =
        id?.let { profileId -> _profiles.value.firstOrNull { it.id == profileId } }

    fun isAlwaysOnVpnEnabled(): Boolean = prefs.getBoolean(KEY_ALWAYS_ON_VPN, false)

    fun setAlwaysOnVpnEnabled(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ALWAYS_ON_VPN, enabled).apply()
    }

    fun upsert(profile: VpnProfile, select: Boolean = true): VpnProfile {
        synchronized(lock) {
            val normalized = normalizeProfile(profile, "Untitled server").copy(
                updatedAt = System.currentTimeMillis()
            )
            val current = _profiles.value.toMutableList()
            val index = current.indexOfFirst { it.id == normalized.id }
            if (index >= 0) current[index] = normalized else current.add(0, normalized)
            val updated = current.sortedByDescending { it.updatedAt }
            val oldSettings = _settings.value
            val newSettings = if (select || oldSettings.lastProfileId == null) {
                oldSettings.copy(lastProfileId = normalized.id)
            } else oldSettings
            persistRepositoryState(updated, newSettings, _profiles.value, oldSettings)
            _profiles.value = updated
            _settings.value = newSettings
            refreshSelected()
            return normalized
        }
    }

    fun upsertAll(items: List<VpnProfile>, selectFirst: Boolean = true): List<VpnProfile> {
        if (items.isEmpty()) return emptyList()
        val saved = mutableListOf<VpnProfile>()
        synchronized(lock) {
            val now = System.currentTimeMillis()
            val current = _profiles.value.toMutableList()
            items.forEachIndexed { index, item ->
                val normalized = normalizeProfile(item, "Imported server ${index + 1}")
                    .copy(updatedAt = now + index)
                val existing = current.indexOfFirst { it.id == normalized.id }
                if (existing >= 0) current[existing] = normalized else current.add(0, normalized)
                saved.add(normalized)
            }
            val updated = current.sortedByDescending { it.updatedAt }
            val oldSettings = _settings.value
            val newSettings = if ((selectFirst || oldSettings.lastProfileId == null) && saved.isNotEmpty()) {
                oldSettings.copy(lastProfileId = saved.first().id)
            } else oldSettings
            persistRepositoryState(updated, newSettings, _profiles.value, oldSettings)
            _profiles.value = updated
            _settings.value = newSettings
            refreshSelected()
        }
        return saved
    }

    fun delete(id: String): Boolean {
        synchronized(lock) {
            val current = _profiles.value
            if (current.none { it.id == id }) return false
            val updated = current.filterNot { it.id == id }
            val oldSettings = _settings.value
            val newSettings = if (oldSettings.lastProfileId == id) {
                oldSettings.copy(lastProfileId = updated.firstOrNull()?.id)
            } else oldSettings
            persistRepositoryState(updated, newSettings, current, oldSettings)
            _profiles.value = updated
            _settings.value = newSettings
            refreshSelected()
            return true
        }
    }

    fun duplicate(id: String, select: Boolean = true): VpnProfile? {
        val source = getProfile(id) ?: return null
        val copy = source.copy(
            id = UUID.randomUUID().toString(),
            name = "${source.name} copy",
            createdAt = System.currentTimeMillis(),
            updatedAt = System.currentTimeMillis()
        )
        return upsert(copy, select = select)
    }

    fun select(id: String) {
        synchronized(lock) {
            val profile = getProfile(id) ?: return
            updateSettings { it.copy(lastProfileId = profile.id) }
            _selectedProfile.value = profile
        }
    }

    fun updateSettings(transform: (AppSettings) -> AppSettings): AppSettings {
        synchronized(lock) {
            val previous = _settings.value
            val updated = normalizeSettings(transform(previous))
            try {
                persistSettings(updated)
            } catch (failure: Throwable) {
                runCatching { persistSettings(previous) }.onFailure(failure::addSuppressed)
                throw failure
            }
            _settings.value = updated
            return updated
        }
    }

    fun exportBackup(): String = synchronized(lock) {
        val root = JSONObject()
            .put("app", "V2-TUN")
            .put("version", 1)
            .put("exportedAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).format(Date()))
            .put("settings", _settings.value.toJson())
            .put("profiles", JSONArray().apply {
                _profiles.value.forEach { put(it.toJson()) }
            })
        root.toString(2)
    }

    fun restoreBackup(text: String, replace: Boolean = false): Result<Int> = runCatching {
        val root = JSONObject(text)
        val array = when {
            root.has("profiles") -> root.getJSONArray("profiles")
            root.has("configs") -> root.getJSONArray("configs")
            else -> throw IllegalArgumentException("This file does not contain a V2-TUN backup.")
        }
        val incoming = buildList {
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val profile = runCatching { VpnProfile.fromJson(item) }.getOrNull() ?: continue
                if (profile.server.isNotBlank() || profile.isJsonBacked) {
                    add(normalizeProfile(profile, "Restored server ${i + 1}"))
                }
            }
        }
        if (incoming.isEmpty()) throw IllegalArgumentException("No valid configurations were found in the backup.")
        if (incoming.map { it.id }.distinct().size != incoming.size) {
            throw IllegalArgumentException("This backup contains duplicate configuration IDs.")
        }

        synchronized(lock) {
            val base = if (replace) emptyList() else _profiles.value
            val importedById = incoming.associateBy { it.id }
            val merged = (base.filterNot { it.id in importedById } + incoming)
                .sortedByDescending { it.updatedAt }
            val currentId = _selectedProfile.value?.id
            val selectedId = when {
                !replace && currentId != null && merged.any { it.id == currentId } -> currentId
                else -> merged.firstOrNull()?.id
            }
            val oldSettings = _settings.value
            val importedSettings = root.optJSONObject("settings")?.let(AppSettings::fromJson)
            val finalSettings = normalizeSettings((importedSettings ?: oldSettings).copy(
                lastProfileId = selectedId,
                onboardingComplete = importedSettings != null || oldSettings.onboardingComplete
            ))

            persistRepositoryState(merged, finalSettings, _profiles.value, oldSettings)
            _profiles.value = merged
            _settings.value = finalSettings
            _selectedProfile.value = resolveSelected(selectedId, merged)
            incoming.size
        }
    }

    private fun normalizeProfile(profile: VpnProfile, fallbackName: String): VpnProfile = profile.copy(
        name = profile.name.trim().ifBlank { fallbackName },
        server = profile.server.trim(),
        port = profile.port.takeIf { it in 1..65535 } ?: when (profile.protocol) {
            VpnProtocol.SSH -> 22
            VpnProtocol.SHADOWSOCKS -> 8388
            else -> 443
        },
        sni = profile.sni.trim(),
        host = profile.host.trim(),
        path = profile.path.trim().ifBlank { "/" },
        serviceName = profile.serviceName.trim(),
        sshPayload = profile.sshPayload.trim(),
        sshRemoteProxy = profile.sshRemoteProxy.trim(),
        sshUdpGwPort = profile.sshUdpGwPort.coerceIn(1, 65535),
        sshPrivateKey = profile.sshPrivateKey.trim()
    )

    private fun normalizeSettings(settings: AppSettings): AppSettings = settings.copy(
        dnsPrimary = settings.dnsPrimary.trim(),
        dnsSecondary = settings.dnsSecondary.trim(),
        mtu = settings.mtu.coerceIn(1200, 1500)
    )

    private fun persistRepositoryState(
        profiles: List<VpnProfile>,
        settings: AppSettings,
        oldProfiles: List<VpnProfile>,
        oldSettings: AppSettings
    ) {
        persistTransaction(profiles, settings)
        try {
            persistProfiles(profiles)
            persistSettings(settings)
            AtomicFile(transactionFile).delete()
        } catch (failure: Throwable) {
            try {
                persistProfiles(oldProfiles)
                persistSettings(oldSettings)
                AtomicFile(transactionFile).delete()
            } catch (rollbackFailure: Throwable) {
                failure.addSuppressed(rollbackFailure)
            }
            throw failure
        }
    }

    private fun persistSettings(settings: AppSettings) {
        if (!prefs.edit().putString(KEY_SETTINGS, settings.toJson().toString()).commit()) {
            throw IOException("Could not save app settings to device storage.")
        }
    }

    private fun refreshSelected() {
        _selectedProfile.value = resolveSelected(_settings.value.lastProfileId, _profiles.value)
    }

    private fun resolveSelected(lastId: String?, items: List<VpnProfile>): VpnProfile? =
        items.firstOrNull { it.id == lastId } ?: items.firstOrNull()

    private fun recoverPendingTransaction() {
        val backup = File("${transactionFile.path}.bak")
        if (!transactionFile.exists() && !backup.exists()) return
        val journal = AtomicFile(transactionFile)
        val root = journal.openRead().bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
        val array = root.optJSONArray("profiles")
            ?: throw IOException("The repository recovery journal has no profile list.")
        val profiles = buildList {
            for (index in 0 until array.length()) {
                val item = array.optJSONObject(index)
                    ?: throw IOException("The repository recovery journal contains an invalid profile.")
                add(VpnProfile.fromJson(item))
            }
        }
        val settingsJson = root.optJSONObject("settings")
            ?: throw IOException("The repository recovery journal has no settings.")
        persistProfiles(profiles)
        persistSettings(normalizeSettings(AppSettings.fromJson(settingsJson)))
        journal.delete()
    }

    private fun loadProfiles(): List<VpnProfile> {
        return runCatching {
            // AtomicFile.openRead() restores its .bak file after an interrupted write.
            val text = AtomicFile(profileFile).openRead().bufferedReader(Charsets.UTF_8).use { it.readText() }
            val array = when {
                text.trimStart().startsWith("[") -> JSONArray(text)
                else -> JSONObject(text).optJSONArray("profiles") ?: JSONArray()
            }
            buildList {
                for (i in 0 until array.length()) {
                    array.optJSONObject(i)?.let { json ->
                        runCatching { VpnProfile.fromJson(json) }.getOrNull()?.let { add(it) }
                    }
                }
            }.sortedByDescending { it.updatedAt }
        }.getOrDefault(emptyList())
    }

    private fun persistProfiles(profiles: List<VpnProfile>) {
        val atomicFile = AtomicFile(profileFile)
        var stream: FileOutputStream? = null
        try {
            val output = atomicFile.startWrite()
            stream = output
            val writer = OutputStreamWriter(output, Charsets.UTF_8)
            val root = JSONObject()
                .put("version", 1)
                .put("profiles", JSONArray().apply { profiles.forEach { put(it.toJson()) } })
            writer.write(root.toString())
            writer.flush()
            output.fd.sync()
            atomicFile.finishWrite(output)
        } catch (failure: Throwable) {
            stream?.let {
                try {
                    atomicFile.failWrite(it)
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
            }
            throw failure
        }
    }

    private fun persistTransaction(profiles: List<VpnProfile>, settings: AppSettings) {
        val atomicFile = AtomicFile(transactionFile)
        var stream: FileOutputStream? = null
        try {
            val output = atomicFile.startWrite()
            stream = output
            val root = JSONObject()
                .put("settings", settings.toJson())
                .put("profiles", JSONArray().apply { profiles.forEach { put(it.toJson()) } })
            val writer = OutputStreamWriter(output, Charsets.UTF_8)
            writer.write(root.toString())
            writer.flush()
            output.fd.sync()
            atomicFile.finishWrite(output)
        } catch (failure: Throwable) {
            stream?.let {
                try {
                    atomicFile.failWrite(it)
                } catch (rollbackFailure: Throwable) {
                    failure.addSuppressed(rollbackFailure)
                }
            }
            throw failure
        }
    }

    private fun loadSettings(): AppSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return AppSettings()
        return runCatching {
            AppSettings.fromJson(JSONObject(raw)).let { settings ->
                // Migrate the original untouched defaults to local/system DNS.
                if (settings.dnsPrimary == "1.1.1.1" && settings.dnsSecondary == "8.8.8.8") {
                    settings.copy(dnsPrimary = "local", dnsSecondary = "")
                } else {
                    settings
                }
            }
        }.getOrDefault(AppSettings())
    }

    companion object {
        private const val KEY_SETTINGS = "settings_json"
        private const val KEY_ALWAYS_ON_VPN = "always_on_vpn_enabled"

        @Volatile
        private var instance: AppRepository? = null

        fun get(context: Context): AppRepository =
            instance ?: synchronized(this) {
                instance ?: AppRepository(context).also { instance = it }
            }
    }
}
