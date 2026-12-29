package kengine.n64runtime

import kengine.n64host.kengine_n64_session_seed
import kotlin.random.Random
import kotlinx.cinterop.ExperimentalForeignApi

/**
 * Call once when starting a game. Keep this stream separate from seeded world generation.
 * The host and game compile together. Internal visibility keeps Random out of
 * the generated C API and lets games that never call this omit it entirely.
 */
@OptIn(ExperimentalForeignApi::class)
internal fun n64SessionRandom(): Random = Random(kengine_n64_session_seed())
