package lol.stag.ob

import app.morphe.patcher.patch.resourcePatch
import org.w3c.dom.Element

private const val STOCK_ID = "com.openbubbles.messaging"
private const val PATCHED_ID = "$STOCK_ID.patched"

/* Extension apps declare this action by name, so it keeps the stock spelling. */
private const val EXTENSION_ACTION = "$STOCK_ID.MadridExtensionService"

@Suppress("unused")
val separatePackage = resourcePatch(
    name = "Install alongside stock OpenBubbles",
    description = "Changes the application ID so the patched app does not replace the store app. " +
        "It starts with no data and needs its own setup.",
    default = false,
) {
    compatibleWith(openBubbles)
    execute {
        fun rewrite(path: String) = document(path).use { dom ->
            val nodes = dom.getElementsByTagName("*")
            var changed = 0
            for (i in 0 until nodes.length) {
                val element = nodes.item(i) as Element
                val attributes = element.attributes
                for (j in 0 until attributes.length) {
                    val attribute = attributes.item(j)
                    val value = attribute.nodeValue
                    if (STOCK_ID !in value || value == EXTENSION_ACTION) continue
                    attribute.nodeValue = value.replace(STOCK_ID, PATCHED_ID)
                    changed++
                }
            }
            checked(changed > 0, "application ID in $path")
        }
        rewrite("AndroidManifest.xml")
        rewrite("res/xml/contacts_authenticator.xml")
        rewrite("res/xml/contacts_sync_adapter.xml")
        rewrite("res/xml/contacts_structure.xml")

        // Tell the two launcher icons apart.
        document("res/values/strings.xml").use { dom ->
            val strings = dom.getElementsByTagName("string")
            val name = (0 until strings.length).map { strings.item(it) as Element }
                .single { it.getAttribute("name") == "app_name" }
            name.textContent = "OpenBubbles Patched"
        }
    }
}
