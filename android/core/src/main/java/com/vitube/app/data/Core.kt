package com.vitube.app.data

import kotlinx.serialization.json.Json

/** JSON settings shared by ViTube and ViMusic (lenient: ignores unknown fields). */
val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    explicitNulls = false
    isLenient = true
}

/** Preferred video codec. */
enum class Codec(val label: String) { AUTO("Auto"), H264("H.264 (best compatibility)"), VP9("VP9"), AV1("AV1") }
