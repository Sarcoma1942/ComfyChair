package sh.hnet.comfychair.model

/** Whole styles for a video: the ready-made ones, and which of them turn everything into something made by hand. */
object Looks {
    private val denied = Regex("\\b(?:not|no|never|nothing|without|unlike|rather than|instead of|isn't|aren't)\\b[^.,;:!?]*", RegexOption.IGNORE_CASE)
    private val made = Regex(
        "\\b(?:anime|manga|cartoons?|[23]D[- ](?:animat\\w+|CG)|(?:animated|animation) (?:film|movie|series|style)|(?:film|movie|style) of animation|comic[- ](?:book|strip)s?|graphic novel|" +
            "(?:pencil|charcoal|ink|crayon) (?:sketch|drawing)(?:es|s)?|hand[- ]drawn|illustrat(?:ion|ions|ed)|watercolou?rs?|(?:oil|acrylic|gouache) paint\\w*|" +
            "claymation|stop[- ]motion|paper[- ]cut\\w*|cut[- ]paper|puppets?|pixel[- ]art|low[- ]poly|cel[- ]shaded)\\b",
        RegexOption.IGNORE_CASE
    )

    /**
     * Whether [style] is a drawn, painted, modelled or animated one, which people and places from photos have to be
     * made over in. Told to keep a face exactly as in a photo, H3 has no way to draw it.
     */
    fun redraws(style: String): Boolean = made.containsMatchIn(denied.replace(style, ""))

    /** Name and words of the styles the library has ready. The kind of picture comes first, as H3's guide wants it. */
    val READY_MADE: List<Pair<String, String>> = listOf(
        "Hand-drawn cartoon" to "The video is a 2D-animated, hand-drawn cartoon, with bold ink outlines, flat bright colours, expressive faces and softly painted backgrounds.",
        "Saturday morning cartoon" to "The video is a 2D-animated 1980s Saturday morning cartoon, with thick black outlines, simple cel shading, strong primary colours and static painted backgrounds.",
        "Comic book" to "The video is a 2D-animated comic book come to life, with heavy black ink lines, printed halftone dots, dramatic flat shadows and saturated colours.",
        "Pencil sketch" to "The video is a 2D-animated pencil sketch on white paper, with loose graphite lines, soft cross-hatched shading, visible paper grain and no colour.",
        "Storybook" to "The video is a 2D-animated children's storybook illustration, with gentle ink lines, soft gouache colours, rounded shapes and cosy textured paper.",
        "Watercolour" to "The video is a moving watercolour painting, with translucent washes of colour that bleed into each other, soft edges and visible paper texture.",
        "Oil painting" to "The video is a moving oil painting, with thick visible brushstrokes, rich layered colours, warm highlights and canvas texture.",
        "3D animated film" to "The video is a 3D CG animated family film, with stylised characters, large expressive eyes, smooth rounded shapes, soft global light and vivid colours.",
        "Claymation" to "The video is claymation, stop-motion animation with clay figures, visible fingerprints in the clay, small handmade sets and slightly jerky movement.",
        "Paper cut-out" to "The video is stop-motion paper cut-out animation, with flat layered shapes of coloured paper, crisp cut edges, small shadows between the layers and slightly jerky movement.",
        "Puppets" to "The video is a puppet show with soft felt puppets, visible stitching, simple button-like eyes, floppy hand-moved limbs and small handmade sets.",
        "Pixel art" to "The video is 2D-animated pixel art from a 16-bit video game, with chunky square pixels, a small palette of bright colours and simple looping movement.",
        "Film noir" to "The video is a 1940s black and white film noir, live-action, with hard light from the side, deep black shadows, drifting smoke and fine film grain.",
        "Silent movie" to "The video is a 1920s black and white silent movie, live-action, with flickering light, scratches and dust on the film, soft dark edges and slightly quick, theatrical movement.",
        "80s VHS" to "The video is a 1980s home video on VHS tape, live-action, with soft smeared colours, scan lines, tracking noise and a slightly wobbly picture.",
        "Old Technicolor" to "The video is a 1950s Technicolor film, live-action, with very rich reds, greens and blues, glossy studio light and fine film grain."
    )
}
