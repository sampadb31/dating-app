package app.wingman.core

/** The dating apps Wingman shows its bubble in. */
enum class DatingApp(val label: String, val packageName: String) {
    BUMBLE("Bumble", "com.bumble.app"),
    TINDER("Tinder", "com.tinder"),
    HINGE("Hinge", "co.hinge.app");

    /** Short id used in saved keys, e.g. "bumble". */
    val id: String get() = name.lowercase()

    companion object {
        val packageNames: Set<String> = entries.map { it.packageName }.toSet()

        fun fromPackage(pkg: CharSequence?): DatingApp? {
            val name = pkg?.toString() ?: return null
            return entries.firstOrNull { it.packageName == name }
        }
    }
}
