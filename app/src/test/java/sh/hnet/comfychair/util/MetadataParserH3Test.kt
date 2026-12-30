package sh.hnet.comfychair.util

import java.io.File
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** What the Info sheet reads from clips made by the built-in H3 workflows. */
class MetadataParserH3Test {
    private fun parse(workflow: String, asText: Boolean = false): GenerationMetadata {
        var text = File("src/main/res/raw/$workflow.json").readText()
        mapOf("steps" to 20, "width" to 16, "height" to 9, "megapixels" to 0.9, "length" to 121, "seed" to 7)
            .forEach { (key, value) -> text = text.replace("\"{{$key}}\"", if (asText) "\"$value\"" else value.toString()) }
        text = text.replace("{{scheduler}}", "simple").replace("{{sampler_name}}", "euler").replace("{{positive_prompt}}", "A long walk")
        val json = JSONObject(text)
        return MetadataParser.parseWorkflowJson((json.optJSONObject("nodes") ?: json).toString())!!
    }

    @Test fun referenceToVideo() {
        val made = parse("r2v_minimax_h3")
        assertEquals("A long walk", made.positivePrompt)
        assertEquals(20, made.steps)
        assertEquals("simple", made.scheduler)
        assertEquals("euler", made.sampler)
        // 0.9 MP at 16:9
        assertEquals(1280 to 736, made.width to made.height)
    }

    @Test fun numbersSentAsText() {
        val made = parse("r2v_minimax_h3", asText = true)
        assertEquals(20, made.steps)
        assertEquals(7L, made.seed)
        assertEquals(1280 to 736, made.width to made.height)
    }

    @Test fun textToVideoHasItsSizeTypedIn() {
        val made = parse("ttv_minimax_h3")
        assertEquals(20, made.steps)
        assertEquals(16 to 9, made.width to made.height)
    }

    @Test fun sizeOfTheSourceVideoIsUnknown() {
        val made = parse("v2v_minimax_h3")
        assertEquals(20, made.steps)
        assertNull(made.width)
    }
}
