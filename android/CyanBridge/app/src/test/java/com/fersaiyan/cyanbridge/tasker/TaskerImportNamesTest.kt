package com.fersaiyan.cyanbridge.tasker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class TaskerImportNamesTest {
    @Test
    fun listsProjectProfileAndTaskNames() {
        val names = TaskerImportNames.parse(
            """
            <TaskerData sr="" dvi="1" tv="6.5.11">
                <Profile sr="prof1" ve="2"><id>1</id><mid0>2</mid0><nme>CB Profile</nme></Profile>
                <Project sr="proj0" ve="2"><name>CB &amp; Friends</name><pids>1</pids><tids>2</tids></Project>
                <Task sr="task2"><id>2</id><nme>CB Handler</nme><Action sr="act0" ve="7"><code>129</code></Action></Task>
            </TaskerData>
            """.trimIndent(),
        )
        assertEquals(listOf("CB & Friends"), names.projects)
        assertEquals(listOf("CB Profile"), names.profiles)
        assertEquals(listOf("CB Handler"), names.tasks)
    }

    @Test
    fun skipsUnnamedItemsAndTheTaskerDataRoot() {
        val names = TaskerImportNames.parse(
            "<TaskerData sr=\"\"><Profile sr=\"prof1\"><id>1</id></Profile><Task sr=\"task2\"><id>2</id></Task></TaskerData>",
        )
        assertTrue(names.isEmpty)
    }

    @Test
    fun instructionsNameEveryItem() {
        val text = TaskerImportNames(listOf("P"), listOf("A", "B"), listOf("T")).replaceInstructions()
        assertTrue(text.contains("Project: P"))
        assertTrue(text.contains("Profiles: A, B"))
        assertTrue(text.contains("Tasks: T"))
        assertTrue(text.contains("force-stopping Tasker undoes it"))
    }

    @Test
    fun bundledGeminiProfileNamesItsHandlerTask() {
        val file = File("src/main/assets/tasker/CyanBridge_Gemini.xml")
        if (!file.isFile) return
        val names = TaskerImportNames.parse(file.readText())
        assertEquals(listOf("CyanBridge Gemini v3"), names.profiles)
        assertEquals(listOf("CyanBridge Gemini Handler"), names.tasks)
    }
}
