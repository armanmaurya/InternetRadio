package com.armanmaurya.internetradio.core.media.recorder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Keeps the recorder's parts apart, so that each can be understood, tested and replaced alone. */
class RecorderStructureTest {

    private val recorder = "com.armanmaurya.internetradio.core.media.recorder"
    private val root = File("src/main/java/${recorder.replace('.', '/')}")
    private val files = root.walk().filter { it.extension == "kt" }.toList()

    /** What each part may use of the others. Only the classes that put them together may use all. */
    private val allowed = mapOf(
        "datasource" to emptySet(),
        "extractor" to emptySet(),
        "muxer" to emptySet(),
        "upstream" to setOf("datasource"),
        "hls" to setOf("datasource", "extractor", "Recorder", "StreamResolver.ResolvedStream")
    )

    @Test
    fun `parts only use the parts below them`() {
        val folders = files.map { it.relativeTo(root).path.substringBefore("/") }.filterNot { it.endsWith(".kt") }.toSet()
        assertEquals(allowed.keys, folders)
        val forbidden = files.filter { it.parentFile != root }.flatMap { file ->
            val part = file.relativeTo(root).path.substringBefore("/")
            file.readLines()
                .filter { it.startsWith("import $recorder.") }
                .map { it.removePrefix("import $recorder.") }
                .filterNot { import -> (allowed.getValue(part) + part).any { import == it || import.startsWith("$it.") } }
                .map { "${file.name} uses $it" }
        }
        assertEquals(emptyList<String>(), forbidden)
    }

    @Test
    fun `each file has one class, which it's named after`() {
        val classOrInterface = Regex("""^(?:[a-z]+ )*(?:class|interface|object) (\w+)""", RegexOption.MULTILINE)
        assertTrue(files.isNotEmpty())
        for (file in files) {
            assertEquals(file.name, listOf(file.nameWithoutExtension), classOrInterface.findAll(file.readText()).map { it.groupValues[1] }.toList())
        }
    }

    @Test
    fun `the app can only use the entry`() {
        val visible = Regex("""^(?!internal |private |import |package )(?:[a-z]+ )*(?:class|interface|object|fun|val|var) """, RegexOption.MULTILINE)
        assertEquals(
            setOf("StreamRecorder", "DefaultStreamRecorder", "RecordingRequest", "RecordingException"),
            files.filter { visible.containsMatchIn(it.readText()) }.map { it.nameWithoutExtension }.toSet()
        )
    }
}
