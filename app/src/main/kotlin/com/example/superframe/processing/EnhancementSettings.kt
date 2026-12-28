package com.example.superframe.processing

import android.content.Context

enum class EnhancementRegion(val label: String, val fraction: Float) {
    FULL_FRAME("全屏", 1f),
    CENTER_80("中心 80%", 0.8f),
    CENTER_60("中心 60%", 0.6f),
}

enum class SuperResolutionProfile(val label: String, val intensity: Int) {
    QUALITY("清晰", 100),
    BALANCED("平衡", 85),
    POWER_SAVER("省电", 65),
}

enum class VfiTarget(val label: String, val enabled: Boolean) {
    FPS_60("30 → 60", true),
    FPS_30("保持 30", false),
}

data class EnhancementSettings(
    val superResolutionEnabled: Boolean = true,
    val frameInterpolationEnabled: Boolean = true,
    val superResolutionRegion: EnhancementRegion = EnhancementRegion.FULL_FRAME,
    val frameInterpolationRegion: EnhancementRegion = EnhancementRegion.FULL_FRAME,
    val superResolutionProfile: SuperResolutionProfile = SuperResolutionProfile.BALANCED,
    val superResolutionIntensity: Int = superResolutionProfile.intensity,
    val frameInterpolationIntensity: Int = 100,
    val vfiTarget: VfiTarget = VfiTarget.FPS_60,
) {
    fun toConfig(width: Int, height: Int): EnhancementConfig = EnhancementConfig(
        superResolution = superResolutionEnabled,
        frameInterpolation = frameInterpolationEnabled && vfiTarget.enabled,
        inputWidth = width,
        inputHeight = height,
        superResolutionRegion = superResolutionRegion,
        frameInterpolationRegion = frameInterpolationRegion,
        superResolutionIntensity = superResolutionIntensity.coerceIn(0, 100),
        frameInterpolationIntensity = frameInterpolationIntensity.coerceIn(0, 100),
    )

    fun withProfile(profile: SuperResolutionProfile): EnhancementSettings = copy(
        superResolutionProfile = profile,
        superResolutionIntensity = profile.intensity,
    )
}

class EnhancementSettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences(PREFERENCES_NAME, Context.MODE_PRIVATE)

    fun load(): EnhancementSettings = EnhancementSettings(
        superResolutionEnabled = preferences.getBoolean(KEY_SR_ENABLED, true),
        frameInterpolationEnabled = preferences.getBoolean(KEY_VFI_ENABLED, true),
        superResolutionRegion = parseRegion(preferences.getString(KEY_SR_REGION, null)),
        frameInterpolationRegion = parseRegion(preferences.getString(KEY_VFI_REGION, null)),
        superResolutionProfile = parseProfile(preferences.getString(KEY_SR_PROFILE, null)),
        superResolutionIntensity = preferences.getInt(KEY_SR_INTENSITY, 85),
        frameInterpolationIntensity = preferences.getInt(KEY_VFI_INTENSITY, 100),
        vfiTarget = runCatching {
            VfiTarget.valueOf(preferences.getString(KEY_VFI_TARGET, VfiTarget.FPS_60.name).orEmpty())
        }.getOrDefault(VfiTarget.FPS_60),
    )

    fun save(settings: EnhancementSettings) {
        preferences.edit()
            .putBoolean(KEY_SR_ENABLED, settings.superResolutionEnabled)
            .putBoolean(KEY_VFI_ENABLED, settings.frameInterpolationEnabled)
            .putString(KEY_SR_REGION, settings.superResolutionRegion.name)
            .putString(KEY_VFI_REGION, settings.frameInterpolationRegion.name)
            .putString(KEY_SR_PROFILE, settings.superResolutionProfile.name)
            .putInt(KEY_SR_INTENSITY, settings.superResolutionIntensity.coerceIn(0, 100))
            .putInt(KEY_VFI_INTENSITY, settings.frameInterpolationIntensity.coerceIn(0, 100))
            .putString(KEY_VFI_TARGET, settings.vfiTarget.name)
            .apply()
    }

    private fun parseRegion(value: String?): EnhancementRegion = runCatching {
        EnhancementRegion.valueOf(value.orEmpty())
    }.getOrDefault(EnhancementRegion.FULL_FRAME)

    private fun parseProfile(value: String?): SuperResolutionProfile = runCatching {
        SuperResolutionProfile.valueOf(value.orEmpty())
    }.getOrDefault(SuperResolutionProfile.BALANCED)

    companion object {
        private const val PREFERENCES_NAME = "superframe_enhancement_settings"
        private const val KEY_SR_ENABLED = "sr_enabled"
        private const val KEY_VFI_ENABLED = "vfi_enabled"
        private const val KEY_SR_REGION = "sr_region"
        private const val KEY_VFI_REGION = "vfi_region"
        private const val KEY_SR_PROFILE = "sr_profile"
        private const val KEY_SR_INTENSITY = "sr_intensity"
        private const val KEY_VFI_INTENSITY = "vfi_intensity"
        private const val KEY_VFI_TARGET = "vfi_target"
    }
}
