package sh.hnet.comfychair.util

import org.json.JSONObject

/**
 * Parsed generation metadata from ComfyUI workflow.
 */
data class GenerationMetadata(
    val positivePrompt: String? = null,
    val negativePrompt: String? = null,
    val seed: Long? = null,
    val steps: Int? = null,
    val cfg: Double? = null,
    val sampler: String? = null,
    val scheduler: String? = null,
    val models: List<String> = emptyList(),
    val loras: List<LoraInfo> = emptyList(),
    val width: Int? = null,
    val height: Int? = null,
    val vaes: List<String> = emptyList(),
    val unets: List<String> = emptyList(),
    /** The file's own size, from its header; larger than [width] × [height] after an upscaler */
    val fileWidth: Int? = null,
    val fileHeight: Int? = null,
    /** Files the workflow loaded from the server's input folder (references), in node order: kind and name */
    val references: List<Pair<String, String>> = emptyList(),
    /** A MiniMax H3 job: "still" (H3 Still) or "video"; null for other workflows */
    val h3Kind: String? = null
)

/**
 * Information about a LoRA model used in generation.
 */
data class LoraInfo(
    val name: String,
    val strength: Double
)

/**
 * Parses ComfyUI workflow JSON into structured metadata.
 */
object MetadataParser {

    /**
     * Parse a ComfyUI workflow JSON string into GenerationMetadata.
     *
     * @param json The workflow JSON string
     * @return Parsed metadata, or null if parsing fails
     */
    fun parseWorkflowJson(json: String): GenerationMetadata? {
        return try {
            val root = JSONObject(json)
            parseWorkflow(root)
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Parse a ComfyUI workflow JSONObject into GenerationMetadata.
     */
    private fun parseWorkflow(root: JSONObject): GenerationMetadata {
        var positivePrompt: String? = null
        var negativePrompt: String? = null
        var seed: Long? = null
        var steps: Int? = null
        var cfg: Double? = null
        var sampler: String? = null
        var scheduler: String? = null
        val models = mutableListOf<String>()
        val loras = mutableListOf<LoraInfo>()
        var width: Int? = null
        var height: Int? = null
        val vaes = mutableListOf<String>()
        val unets = mutableListOf<String>()

        // Build node type map and connection graph
        val nodeTypes = mutableMapOf<String, String>() // nodeId -> class_type
        val nodeInputs = mutableMapOf<String, JSONObject>() // nodeId -> inputs
        val clipTexts = mutableMapOf<String, String>() // nodeId -> text (for CLIPTextEncode nodes)

        // Track KSampler positive/negative source connections (nodeId to outputSlot)
        val positiveSourceConnections = mutableListOf<Pair<String, Int>>()
        val negativeSourceConnections = mutableListOf<Pair<String, Int>>()

        // First pass: collect all node data
        val nodeIterator = root.keys()
        while (nodeIterator.hasNext()) {
            val nodeId = nodeIterator.next()
            val node = root.optJSONObject(nodeId) ?: continue
            val classType = node.optString("class_type", "")
            val inputs = node.optJSONObject("inputs") ?: continue

            nodeTypes[nodeId] = classType
            nodeInputs[nodeId] = inputs

            when {
                // KSampler variants
                classType.startsWith("KSampler") -> {
                    seed = extractSeed(inputs)
                    steps = inputs.optInt("steps", 0).takeIf { it > 0 }
                    cfg = inputs.optDouble("cfg", 0.0).takeIf { it > 0 }
                    sampler = inputs.optString("sampler_name", "").takeIf { it.isNotEmpty() }
                    scheduler = inputs.optString("scheduler", "").takeIf { it.isNotEmpty() }

                    // Record which nodes connect to positive/negative inputs (with output slot)
                    val positive = inputs.opt("positive")
                    val negative = inputs.opt("negative")
                    if (positive is org.json.JSONArray && positive.length() >= 2) {
                        positiveSourceConnections.add(positive.optString(0) to positive.optInt(1, 0))
                    }
                    if (negative is org.json.JSONArray && negative.length() >= 2) {
                        negativeSourceConnections.add(negative.optString(0) to negative.optInt(1, 0))
                    }
                }

                // CLIP Text Encode
                classType == "CLIPTextEncode" -> {
                    val text = inputs.optString("text", "").takeIf { it.isNotEmpty() }
                    if (text != null) {
                        clipTexts[nodeId] = text
                    }
                }

                // Checkpoint loaders
                classType in listOf("CheckpointLoaderSimple", "CheckpointLoader") -> {
                    val modelName = inputs.optString("ckpt_name", "").takeIf { it.isNotEmpty() }
                    if (modelName != null && modelName !in models) {
                        models.add(modelName)
                    }
                }

                // UNET loaders
                classType == "UNETLoader" -> {
                    val unetName = inputs.optString("unet_name", "").takeIf { it.isNotEmpty() }
                    if (unetName != null && unetName !in unets) {
                        unets.add(unetName)
                    }
                }

                // VAE loaders
                classType == "VAELoader" -> {
                    val vaeName = inputs.optString("vae_name", "").takeIf { it.isNotEmpty() }
                    if (vaeName != null && vaeName !in vaes) {
                        vaes.add(vaeName)
                    }
                }

                // LoRA loaders
                classType.contains("LoraLoader") -> {
                    val loraName = inputs.optString("lora_name", "").takeIf { it.isNotEmpty() }
                    val strength = inputs.optDouble("strength_model", 1.0)
                    if (loraName != null) {
                        loras.add(LoraInfo(loraName, strength))
                    }
                }

                // Latent image size
                classType in listOf("EmptyLatentImage", "EmptySD3LatentImage", "EmptyMochiLatentVideo", "EmptyHunyuanLatentVideo") -> {
                    width = inputs.optInt("width", 0).takeIf { it > 0 }
                    height = inputs.optInt("height", 0).takeIf { it > 0 }
                }
            }
        }

        // Trace back from positive/negative sources to find CLIPTextEncode nodes
        val positiveClipNodeIds = mutableSetOf<String>()
        for ((sourceNodeId, outputSlot) in positiveSourceConnections) {
            val clipNodeId = traceToClipTextEncode(sourceNodeId, outputSlot, nodeTypes, nodeInputs)
            if (clipNodeId != null && clipTexts.containsKey(clipNodeId)) {
                positivePrompt = clipTexts[clipNodeId]
                positiveClipNodeIds.add(clipNodeId)
            }
        }

        for ((sourceNodeId, outputSlot) in negativeSourceConnections) {
            val clipNodeId = traceToClipTextEncode(sourceNodeId, outputSlot, nodeTypes, nodeInputs)
            // The encoder already feeding the positive input is not a negative prompt
            if (clipNodeId != null && clipTexts.containsKey(clipNodeId) && clipNodeId !in positiveClipNodeIds) {
                negativePrompt = clipTexts[clipNodeId]
            }
        }

        // Fallback: if we couldn't determine prompts from connections,
        // use first two CLIP text nodes
        if (positivePrompt == null && clipTexts.isNotEmpty()) {
            val entries = clipTexts.entries.toList()
            positivePrompt = entries[0].value
            if (negativePrompt == null && entries.size > 1) {
                negativePrompt = entries[1].value
            }
        }

        // MiniMax H3: the prompt is on its own node, the seed on RandomNoise; the references are the files it loads
        val h3Node = nodeTypes.entries.firstOrNull { it.value.startsWith("MiniMaxH3") }
        val h3Kind = h3Node?.let {
            val still = nodeTypes.entries.any { (id, type) ->
                (type == "SaveVideo" || type == "SaveImage") && nodeInputs[id]?.optString("filename_prefix").orEmpty().contains("ComfyChair-still")
            }
            if (still) "still" else "video"
        }
        if (positivePrompt == null && h3Node != null) {
            positivePrompt = nodeInputs[h3Node.key]?.opt("prompt")?.let { it as? String }?.takeIf { it.isNotEmpty() }
        }
        if (seed == null) {
            seed = nodeTypes.entries.firstOrNull { it.value == "RandomNoise" }
                ?.let { nodeInputs[it.key]?.opt("noise_seed") }
                ?.let { (it as? Number)?.toLong() ?: (it as? String)?.toLongOrNull() }
        }
        // H3's steps are on their own scheduler node, its size on its own node or worked out by the nodes before it
        if (h3Node != null) {
            nodeTypes.entries.firstOrNull { it.value == "BasicScheduler" }?.let { nodeInputs[it.key] }?.let { inputs ->
                if (steps == null) steps = number(inputs.opt("steps"), nodeTypes, nodeInputs)?.toInt()?.takeIf { it > 0 }
                if (scheduler == null) scheduler = (inputs.opt("scheduler") as? String)?.takeIf { it.isNotEmpty() }
            }
            val inputs = nodeInputs[h3Node.key]
            val w = number(inputs?.opt("width"), nodeTypes, nodeInputs)?.toInt()
            val h = number(inputs?.opt("height"), nodeTypes, nodeInputs)?.toInt()
            if (width == null && height == null && w != null && h != null && w > 0 && h > 0) {
                width = w
                height = h
            }
        }
        val references = nodeTypes.entries
            .sortedBy { it.key }
            .mapNotNull { (id, type) ->
                val inputs = nodeInputs[id] ?: return@mapNotNull null
                when (type) {
                    "LoadImage" -> (inputs.opt("image") as? String)?.let { "image" to it }
                    "LoadVideo" -> (inputs.opt("file") as? String)?.let { "video" to it }
                    "LoadAudio" -> (inputs.opt("audio") as? String)?.let { "audio" to it }
                    else -> null
                }
            }

        return GenerationMetadata(
            references = references,
            h3Kind = h3Kind,
            positivePrompt = positivePrompt,
            negativePrompt = negativePrompt,
            seed = seed,
            steps = steps,
            cfg = cfg,
            sampler = sampler,
            scheduler = scheduler,
            models = models,
            loras = loras,
            width = width,
            height = height,
            vaes = vaes,
            unets = unets
        )
    }

    /** The size from an aspect ratio and megapixels, as the Reference to Video workflow has ComfyUI work it out */
    private val SIZE_EXPRESSION = Regex("""max\(32, round\(sqrt\(c \* 1048576 \* ([ab]) / ([ab])\) / 32\) \* 32\)""")

    /** A number as such or as text, as the app sends them */
    private fun plain(value: Any?): Double? = (value as? Number)?.toDouble() ?: (value as? String)?.toDoubleOrNull()

    /** An input's number: typed in, or from the number or size node it's linked to; null when only the server knows it. */
    private fun number(input: Any?, nodeTypes: Map<String, String>, nodeInputs: Map<String, JSONObject>): Double? {
        plain(input)?.let { return it }
        val source = (input as? org.json.JSONArray)?.optString(0) ?: return null
        val inputs = nodeInputs[source] ?: return null
        return when (nodeTypes[source]) {
            "PrimitiveInt", "PrimitiveFloat" -> plain(inputs.opt("value"))
            "ComfyMathExpression" -> {
                val (over, under) = SIZE_EXPRESSION.matchEntire(inputs.optString("expression"))?.destructured ?: return null
                fun value(name: String) = (inputs.opt("values.$name") as? org.json.JSONArray)?.optString(0)
                    ?.let { plain(nodeInputs[it]?.opt("value")) }?.takeIf { it > 0 }
                val a = value(over) ?: return null
                val b = value(under) ?: return null
                val c = value("c") ?: return null
                maxOf(32.0, Math.rint(Math.sqrt(c * 1048576 * a / b) / 32) * 32)
            }
            else -> null
        }
    }

    /**
     * Trace backwards from a node to find the source CLIPTextEncode node.
     * Handles intermediate conditioning nodes by following the connection chain.
     *
     * @param startNodeId The node to start tracing from
     * @param outputSlot The output slot being traced (0 typically means positive, 1 means negative for multi-output nodes)
     * @param nodeTypes Map of node IDs to their class types
     * @param nodeInputs Map of node IDs to their inputs
     * @param visited Set of already visited nodes to prevent cycles
     */
    private fun traceToClipTextEncode(
        startNodeId: String,
        outputSlot: Int,
        nodeTypes: Map<String, String>,
        nodeInputs: Map<String, JSONObject>,
        visited: MutableSet<String> = mutableSetOf()
    ): String? {
        val visitKey = "$startNodeId:$outputSlot"
        if (visitKey in visited) return null
        visited.add(visitKey)

        val nodeType = nodeTypes[startNodeId] ?: return null

        // If this is a CLIPTextEncode, we found it
        if (nodeType == "CLIPTextEncode") {
            return startNodeId
        }

        // Zeroed conditioning carries no text (models without a negative prompt, e.g. Flux, Krea-2)
        if (nodeType == "ConditioningZeroOut") {
            return null
        }

        val inputs = nodeInputs[startNodeId] ?: return null

        // For nodes that output both positive and negative conditioning (like WanImageToVideo),
        // output slot 0 corresponds to "positive" input, slot 1 to "negative" input
        if (outputSlot == 0) {
            // Try positive input first
            val positiveInput = inputs.opt("positive")
            if (positiveInput is org.json.JSONArray && positiveInput.length() >= 2) {
                val sourceNodeId = positiveInput.optString(0)
                val sourceSlot = positiveInput.optInt(1, 0)
                val result = traceToClipTextEncode(sourceNodeId, sourceSlot, nodeTypes, nodeInputs, visited)
                if (result != null) return result
            }
        } else if (outputSlot == 1) {
            // Try negative input first
            val negativeInput = inputs.opt("negative")
            if (negativeInput is org.json.JSONArray && negativeInput.length() >= 2) {
                val sourceNodeId = negativeInput.optString(0)
                val sourceSlot = negativeInput.optInt(1, 0)
                val result = traceToClipTextEncode(sourceNodeId, sourceSlot, nodeTypes, nodeInputs, visited)
                if (result != null) return result
            }
        }

        // For single-output conditioning nodes, check common input names
        val conditioningInputs = listOf("conditioning", "conditioning_1", "conditioning_2", "cond", "positive", "negative")
        for (inputName in conditioningInputs) {
            val input = inputs.opt(inputName)
            if (input is org.json.JSONArray && input.length() >= 2) {
                val sourceNodeId = input.optString(0)
                val sourceSlot = input.optInt(1, 0)
                val result = traceToClipTextEncode(sourceNodeId, sourceSlot, nodeTypes, nodeInputs, visited)
                if (result != null) return result
            }
        }

        return null
    }

    /**
     * Extract seed from KSampler inputs.
     * Handles both direct seed values and control_after_generate pattern.
     */
    private fun extractSeed(inputs: JSONObject): Long? {
        // Try direct seed value
        val seed = inputs.optLong("seed", Long.MIN_VALUE)
        if (seed != Long.MIN_VALUE && seed >= 0) {
            return seed
        }

        // Try noise_seed (used in some samplers)
        val noiseSeed = inputs.optLong("noise_seed", Long.MIN_VALUE)
        if (noiseSeed != Long.MIN_VALUE && noiseSeed >= 0) {
            return noiseSeed
        }

        return null
    }
}
