package com.example.stockocr

internal object CtcDecoder {
    fun decode(
        logits: FloatArray,
        timeSteps: Int,
        classes: Int,
        dictionary: List<String>
    ): Pair<String, Float> {
        require(timeSteps > 0) { "CTC output must contain at least one time step" }
        require(classes > 1) { "CTC output must contain a blank class and at least one character" }
        require(logits.size == timeSteps * classes) { "CTC logits do not match the output shape" }
        require(dictionary.size == classes - 1) {
            "CTC class count ($classes) does not match dictionary size (${dictionary.size}) plus blank"
        }
        require(logits.all { it.isFinite() }) { "CTC output contains a non-finite logit" }

        val text = StringBuilder()
        var previous = -1
        var confidenceTotal = 0.0
        var emitted = 0

        for (step in 0 until timeSteps) {
            val offset = step * classes
            var best = 0
            var maxLogit = Float.NEGATIVE_INFINITY
            for (classIndex in 0 until classes) {
                val value = logits[offset + classIndex]
                if (value > maxLogit) {
                    best = classIndex
                    maxLogit = value
                }
            }

            if (best != 0 && best != previous) {
                val token = dictionary.getOrNull(best - 1)
                if (token != null) {
                    text.append(token)
                    var expSum = 0.0
                    for (classIndex in 0 until classes) {
                        expSum += kotlin.math.exp(
                            (logits[offset + classIndex] - maxLogit).toDouble()
                        )
                    }
                    confidenceTotal += 1.0 / expSum
                    emitted++
                }
            }
            previous = best
        }

        val confidence = if (emitted == 0) 0f else {
            (confidenceTotal / emitted).toFloat().coerceIn(0f, 1f)
        }
        return text.toString() to confidence
    }
}
