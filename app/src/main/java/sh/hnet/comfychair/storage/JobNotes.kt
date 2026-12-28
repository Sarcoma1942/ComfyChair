package sh.hnet.comfychair.storage

import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * Something kept for each of the server's jobs, by job id: a line a job, so adding a few to tens of thousands writes
 * only those few. Of a job noted twice the later note counts.
 *
 * @param old Where all of them were kept before, as one JSON object; taken over by the first [read]
 */
class JobNotes(private val file: File, private val old: File) {

    /** Every note; [parse] turns what was given to [add] into what it means, null to leave it out. */
    fun <T : Any> read(parse: (Any) -> T?): Map<String, T> {
        val notes = LinkedHashMap<String, T>()
        if (old.exists()) {
            val all = runCatching { JSONObject(old.readText()) }.getOrNull()
            if (all != null) {
                // Those of the lines are newer
                val lines = if (file.exists()) file.readText() else ""
                val temp = File(file.parentFile, file.name + ".tmp")
                temp.bufferedWriter().use { out ->
                    all.keys().forEach { id -> all.opt(id)?.let { out.write(line(id, it)) } }
                    out.write(lines)
                }
                if (temp.renameTo(file)) old.delete()
            }
        }
        if (file.exists()) file.forEachLine { line ->
            // A line cut short by the app's end is one job to look at again
            runCatching {
                if (line.isNotEmpty()) JSONArray(line).let { a -> parse(a.get(1))?.let { notes[a.getString(0)] = it } }
            }
        }
        return notes
    }

    /** Adds [notes]: a text or a JSONObject for each job. */
    fun add(notes: Map<String, Any>) {
        if (notes.isNotEmpty()) file.appendText(notes.entries.joinToString("") { (id, note) -> line(id, note) })
    }

    // The line break comes first, so a line cut short doesn't spoil the next one
    private fun line(id: String, note: Any) = "\n" + JSONArray().put(id).put(note).toString()
}
