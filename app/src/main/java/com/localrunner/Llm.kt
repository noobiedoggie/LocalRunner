package com.localrunner

/** llama.cpp engine (app/src/main/cpp/llm.cpp). All calls must come from one thread, except [progress]. */
object Llm {
    fun interface Sink { fun onBytes(b: ByteArray) }

    init { System.loadLibrary("llm") }

    external fun init(libDir: String)
    external fun load(path: String, nCtx: Int, nThreads: Int): Boolean
    external fun free()
    external fun nPast(): Int
    external fun nCtx(): Int
    external fun countTokens(text: ByteArray): Int
    external fun reset()
    external fun append(text: ByteArray): Boolean
    external fun saveState(path: String): Boolean
    external fun loadState(path: String): Boolean
    external fun stop()
    external fun progress(): Int
    external fun generate(maxTokens: Int, temp: Float, topP: Float, topK: Int, presence: Float, sink: Sink): Int
}
