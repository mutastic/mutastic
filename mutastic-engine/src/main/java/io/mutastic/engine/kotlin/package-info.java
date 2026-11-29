/// What kotlinc writes that isn't in the source: a data class's methods, a `lateinit`'s getter and
/// checks, a default argument's stand-in, a coroutine's state machine, Compose's machinery, and the
/// names kotlinc gives what it writes. A part of the engine: it stands on the api and
/// [io.mutastic.engine.code] alone, and the core combines it.
@NullMarked
package io.mutastic.engine.kotlin;

import org.jspecify.annotations.NullMarked;
