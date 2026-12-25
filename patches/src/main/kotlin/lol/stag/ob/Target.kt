package lol.stag.ob

import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.SupportedAbi
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

internal val openBubbles = Compatibility(
    packageName = "com.openbubbles.messaging",
    name = "OpenBubbles",
    targets = listOf(AppTarget(version = "2.0.0", versionCodes = mapOf(SupportedAbi.ARM64_V8A to 20002304), minSdk = 28)),
)

internal fun MutableMethodImplementation.oneCall(owner: String, name: String): Int =
    instructions.indices.singleOrNull { index ->
        val method = (instructions[index] as? ReferenceInstruction)?.reference as? MethodReference
        method?.definingClass == owner && method.name == name
    } ?: throw PatchException("Expected exactly one call to $owner->$name")

internal fun checked(condition: Boolean, detail: String) {
    if (!condition) throw PatchException("OpenBubbles 20002304 fingerprint mismatch: $detail")
}
