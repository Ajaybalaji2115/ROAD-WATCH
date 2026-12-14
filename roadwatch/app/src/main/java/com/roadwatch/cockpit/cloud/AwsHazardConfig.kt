package com.roadwatch.cockpit.cloud

import android.content.Context

enum class CloudSyncStatus(val displayLabel: String) {
    SAMPLE_FALLBACK("Coimbatore Sample"),
    SYNCING("Syncing AWS S3..."),
    S3_CONNECTED("AWS S3 Live"),
    CACHED_OFFLINE("Cached Offline"),
    ERROR("S3 Sync Error"),
}

data class CloudHazardUiState(
    val s3HazardsUrl: String = "",
    val lambdaUploadUrl: String = "",
    val syncStatus: CloudSyncStatus = CloudSyncStatus.SAMPLE_FALLBACK,
    val totalCloudHazards: Int = 0,
    val lastSyncedAtMillis: Long? = null,
    val statusMessage: String = "Using Coimbatore sample pothole dataset (no AWS URL set)",
    val isUploadingReport: Boolean = false,
) {
    val isS3Configured: Boolean
        get() = s3HazardsUrl.isNotBlank()
}

interface AwsConfigStore {
    fun getS3HazardsUrl(): String
    fun setS3HazardsUrl(url: String)
    fun getLambdaUploadUrl(): String
    fun setLambdaUploadUrl(url: String)
    fun getCachedHazardsJson(): String?
    fun setCachedHazardsJson(json: String?)
    fun getLastSyncedAtMillis(): Long?
    fun setLastSyncedAtMillis(millis: Long?)
}

class SharedPreferencesAwsConfigStore(context: Context) : AwsConfigStore {
    private val prefs = context.applicationContext.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE,
    )

    override fun getS3HazardsUrl(): String =
        prefs.getString(KEY_S3_HAZARDS_URL, DEFAULT_S3_HAZARDS_URL).orEmpty().trim()

    override fun setS3HazardsUrl(url: String) {
        prefs.edit().putString(KEY_S3_HAZARDS_URL, url.trim()).apply()
    }

    override fun getLambdaUploadUrl(): String =
        prefs.getString(KEY_LAMBDA_UPLOAD_URL, DEFAULT_LAMBDA_UPLOAD_URL).orEmpty().trim()

    override fun setLambdaUploadUrl(url: String) {
        prefs.edit().putString(KEY_LAMBDA_UPLOAD_URL, url.trim()).apply()
    }

    override fun getCachedHazardsJson(): String? =
        prefs.getString(KEY_CACHED_HAZARDS_JSON, null)?.takeIf { it.isNotBlank() }

    override fun setCachedHazardsJson(json: String?) {
        if (json.isNullOrBlank()) {
            prefs.edit().remove(KEY_CACHED_HAZARDS_JSON).apply()
        } else {
            prefs.edit().putString(KEY_CACHED_HAZARDS_JSON, json).apply()
        }
    }

    override fun getLastSyncedAtMillis(): Long? {
        val value = prefs.getLong(KEY_LAST_SYNCED_AT_MILLIS, -1L)
        return if (value > 0L) value else null
    }

    override fun setLastSyncedAtMillis(millis: Long?) {
        if (millis == null || millis <= 0L) {
            prefs.edit().remove(KEY_LAST_SYNCED_AT_MILLIS).apply()
        } else {
            prefs.edit().putLong(KEY_LAST_SYNCED_AT_MILLIS, millis).apply()
        }
    }

    companion object {
        private const val PREFS_NAME = "roadwatch_aws_cloud_prefs"
        private const val KEY_S3_HAZARDS_URL = "s3_hazards_url"
        private const val KEY_LAMBDA_UPLOAD_URL = "lambda_upload_url"
        private const val KEY_CACHED_HAZARDS_JSON = "cached_hazards_json"
        private const val KEY_LAST_SYNCED_AT_MILLIS = "last_synced_at_millis"

        // Default AWS S3 object URL provided for the Coimbatore demo bucket; editable anytime in the app UI.
        const val DEFAULT_S3_HAZARDS_URL =
            "https://roadwatch-coimbatore-demo.s3.us-east-1.amazonaws.com/hazard.json"
        const val DEFAULT_LAMBDA_UPLOAD_URL =
            "https://6a2tml7hdgvejvtzkmcqwozmaq0eihlv.lambda-url.us-east-1.on.aws/"
    }
}

class InMemoryAwsConfigStore(
    private var s3Url: String = "",
    private var lambdaUrl: String = "",
    private var cachedJson: String? = null,
    private var lastSyncedAt: Long? = null,
) : AwsConfigStore {
    override fun getS3HazardsUrl(): String = s3Url
    override fun setS3HazardsUrl(url: String) { s3Url = url.trim() }
    override fun getLambdaUploadUrl(): String = lambdaUrl
    override fun setLambdaUploadUrl(url: String) { lambdaUrl = url.trim() }
    override fun getCachedHazardsJson(): String? = cachedJson
    override fun setCachedHazardsJson(json: String?) { cachedJson = json }
    override fun getLastSyncedAtMillis(): Long? = lastSyncedAt
    override fun setLastSyncedAtMillis(millis: Long?) { lastSyncedAt = millis }
}
