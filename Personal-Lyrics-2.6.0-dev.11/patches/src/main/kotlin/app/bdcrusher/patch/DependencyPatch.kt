package app.bdcrusher.patch

import app.morphe.patcher.patch.Patch
import app.morphe.patcher.patch.PatchDefinition
import app.morphe.patcher.patch.patch

/** Supporting patches keep their implementations but are not selectable. */
@Suppress("UNUSED_PARAMETER")
internal fun dependencyPatch(
    name: String? = null,
    description: String? = null,
    default: Boolean = true,
    block: PatchDefinition.() -> Unit = {},
): Patch = patch(description = description, default = default, block = block)
