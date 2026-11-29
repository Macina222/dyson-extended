package pl.mzych.dyson.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DysonNowResponse(
    val timestamp: String,
    @SerialName("timestamp_display") val timestampDisplay: String,
    @SerialName("age_seconds") val ageSeconds: Int,
    val aqi: AqiSummary,
    val pollutants: PollutantsMap,
    val climate: ClimateInfo,
    val state: DeviceState
)

@Serializable
data class AqiSummary(
    val tier: String,
    val color: String,
    @SerialName("dominant_key") val dominantKey: String,
    @SerialName("dominant_label") val dominantLabel: String,
    @SerialName("dominant_value") val dominantValue: Double,
    @SerialName("dominant_unit") val dominantUnit: String
)

@Serializable
data class PollutantsMap(
    val pm25: PollutantReading,
    val pm10: PollutantReading,
    val voc: PollutantReading,
    val nox: PollutantReading,
    val hcho: PollutantReading
)

@Serializable
data class PollutantReading(
    val label: String,
    val value: Double,
    val unit: String,
    val tier: String,
    val color: String
)

@Serializable
data class ClimateInfo(
    @SerialName("temp_c") val tempC: Double,
    @SerialName("humidity_pct") val humidityPct: Double,
    @SerialName("optimal_humidity_range") val optimalHumidityRange: List<Double>,
    @SerialName("target_humidity_pct") val targetHumidityPct: Double
)

@Serializable
data class DeviceState(
    val power: String,
    @SerialName("fan_speed") val fanSpeed: String,
    @SerialName("auto_mode") val autoMode: String,
    @SerialName("humidifier_enabled") val humidifierEnabled: Boolean,
    @SerialName("mist_active") val mistActive: Boolean,
    @SerialName("auto_humidity") val autoHumidity: Boolean,
    @SerialName("water_tank_ok") val waterTankOk: Boolean,
    @SerialName("water_alert_code") val waterAlertCode: String,
    @SerialName("filter_life_pct") val filterLifePct: Double,
    @SerialName("deep_clean_hours_left") val deepCleanHoursLeft: Double,
    @SerialName("deep_clean_cycle_hours") val deepCleanCycleHours: Double,
    @SerialName("mist_duty_24h_pct") val mistDuty24hPct: Double
)

@Serializable
data class DysonHistoryResponse(
    val hours: Int,
    @SerialName("step_min") val stepMin: Int,
    val points: List<HistoryPoint>
)

@Serializable
data class HistoryPoint(
    val t: String,
    val ts: String,
    val pm25: Double? = null,
    val pm10: Double? = null,
    val voc: Double? = null,
    val nox: Double? = null,
    val hcho: Double? = null,
    @SerialName("temp_c") val tempC: Double? = null,
    @SerialName("humidity_pct") val humidityPct: Double? = null
)