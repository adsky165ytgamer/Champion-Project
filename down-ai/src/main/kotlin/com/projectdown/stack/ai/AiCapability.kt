package com.projectdown.stack.ai

enum class AiCapability {
    TEXT_GENERATION,
    SUMMARIZATION,
    EMBEDDINGS,
    VISION_QA,
    CLASSIFICATION
}

enum class AiSharingPolicy {
    SHARE_BY_CAPABILITY,
    PIN_EXACT_MODEL,
    ISOLATED_PRIVATE
}

data class DownAiModelSpec(
    val modelId: String,
    val modelPath: String,
    val capabilities: Set<AiCapability>,
    val quantization: String = "INT4",
    val maxTokens: Int = 512,
    val maxTopK: Int = 40,
    val minDeviceRamMb: Long = 3072L,
    val estimatedPeakRamMb: Int = 512
)

data class AiInferenceConfig(
    val topK: Int = 40,
    val topP: Float = 0.95f,
    val temperature: Float = 0.7f
)
