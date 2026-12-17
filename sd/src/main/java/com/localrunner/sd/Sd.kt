package com.localrunner.sd

/** stable-diffusion.cpp, loaded only when an image is requested. */
object Sd {
    init { System.loadLibrary("sd") }

    /** RGB bytes (width*height*3) or null; see [lastError]. Empty [llm]: [model] is one checkpoint file. */
    external fun generate(
        model: String, llm: String, vae: String, prompt: String, negative: String,
        width: Int, height: Int, steps: Int, cfg: Float, seed: Long, threads: Int,
    ): ByteArray?

    external fun lastError(): String

    /** Stops a [generate] running on another thread; it then returns null. */
    external fun cancel()
}
