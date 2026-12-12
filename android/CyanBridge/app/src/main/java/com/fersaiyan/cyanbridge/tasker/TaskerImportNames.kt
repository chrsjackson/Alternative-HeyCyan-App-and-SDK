package com.fersaiyan.cyanbridge.tasker

/**
 * The named items a Tasker XML file (profile or project) adds when imported.
 *
 * Tasker refuses the whole import with "the name '…' already exists" when any of these names is
 * already in the user's setup, which is what happens on a re-import or an update over an earlier
 * copy. Tasker has no replace-on-import, so CyanBridge lists the names and asks the user to delete
 * the old copies first.
 */
data class TaskerImportNames(
    val projects: List<String>,
    val profiles: List<String>,
    val tasks: List<String>,
) {
    val isEmpty: Boolean get() = projects.isEmpty() && profiles.isEmpty() && tasks.isEmpty()

    /** What the user sees before CyanBridge hands the file to Tasker. */
    fun replaceInstructions(): String = buildString {
        append("Tasker stops the import if any of these names is already there, for example from an earlier import:\n")
        if (projects.isNotEmpty()) append("\nProject: ").append(projects.joinToString(", "))
        if (profiles.isNotEmpty()) append("\nProfiles: ").append(profiles.joinToString(", "))
        if (tasks.isNotEmpty()) append("\nTasks: ").append(tasks.joinToString(", "))
        append("\n\nIf you see them in Tasker, delete them first: long-press each one and tap the trash icon. ")
        append("Profiles are on the Profiles tab and tasks on the Tasks tab; check every project tab, including Base. ")
        append("Leave Tasker with the back button, or Menu, Exit, Save, so it keeps the change; force-stopping Tasker undoes it. ")
        append("Then come back and tap Import.")
    }

    companion object {
        fun parse(xml: String): TaskerImportNames = TaskerImportNames(
            projects = names(xml, element = "Project", nameTag = "name"),
            profiles = names(xml, element = "Profile", nameTag = "nme"),
            tasks = names(xml, element = "Task", nameTag = "nme"),
        )

        // `<Task(?:\s[^>]*)?>` never matches `<TaskerData`: the tag name must end at a space or `>`.
        private fun names(xml: String, element: String, nameTag: String): List<String> {
            val block = Regex("<$element(?:\\s[^>]*)?>(.*?)</$element>", RegexOption.DOT_MATCHES_ALL)
            val name = Regex("<$nameTag>(.*?)</$nameTag>", RegexOption.DOT_MATCHES_ALL)
            return block.findAll(xml)
                .mapNotNull { name.find(it.groupValues[1])?.groupValues?.get(1) }
                .map { unescape(it).trim() }
                .filter(String::isNotEmpty)
                .distinct()
                .toList()
        }

        private fun unescape(text: String): String = text
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&amp;", "&")
    }
}
