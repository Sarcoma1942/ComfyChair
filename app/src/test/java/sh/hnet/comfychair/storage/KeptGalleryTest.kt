package sh.hnet.comfychair.storage

import org.junit.Assert.assertEquals
import org.junit.Test
import sh.hnet.comfychair.model.GallerySort
import sh.hnet.comfychair.util.ServerInputs
import sh.hnet.comfychair.viewmodel.GalleryItem

class KeptGalleryTest {
    private fun job(name: String, time: Long, subfolder: String = "", type: String = "output") =
        GalleryItem("job-$name", name, subfolder, type, ServerInputs.isVideoName(name), time = time)
    private fun names(items: List<GalleryItem>) = items.map { it.filename }

    @Test
    fun filesDeletedOnTheServerAreLeftOut() {
        val items = listOf(
            job("here.mp4", 5), job("gone.mp4", 4), job("elsewhere.mp4", 3, subfolder = "video"),
            job("preview.png", 2, type = "temp"), job("sound.flac", 1)
        )
        assertEquals(
            listOf("here.mp4", "elsewhere.mp4", "preview.png", "sound.flac"),
            names(KeptGallery.withoutGone(items, listOf("here.mp4", "other.png"), ServerInputs::isListed))
        )
    }

    @Test
    fun aNameUsedAgainIsTheNewestJobs() {
        val newer = job("a_00001_.png", 9).copy(promptId = "new")
        assertEquals(listOf(newer), KeptGallery.withoutGone(listOf(newer, job("a_00001_.png", 3)), listOf("a_00001_.png"), ServerInputs::isListed))
    }

    @Test
    fun everythingFollowsTheFilesDates() {
        // The listing is newest first; "old-job" was kept before times were
        val listing = listOf("fresh.png", "b.mp4", "between.png", "old-job.png", "a.mp4", "Oldest.png")
        val all = KeptGallery.withOutputFolder(listOf(job("b.mp4", 200), job("a.mp4", 100), job("old-job.png", 0)), listing, emptySet(), ServerInputs::isVideoName)
        assertEquals(listOf("fresh.png", "b.mp4", "a.mp4", "Oldest.png"), names(all).filter { it !in setOf("between.png", "old-job.png") })
        assertEquals(setOf("between.png", "old-job.png"), names(all).subList(2, 4).toSet())
        assertEquals("Oldest.png", GallerySort.OLDEST.of(all).first().filename)
        assertEquals(listOf("a.mp4", "b.mp4", "between.png", "fresh.png", "old-job.png", "Oldest.png"), names(GallerySort.NAME.of(all)))
        assertEquals(all, GallerySort.NEWEST.of(all))
    }

    @Test
    fun aDeletedJobsFilesDontComeBackFromTheFolder() {
        val deleted = job("a.mp4", 100)
        val listing = listOf("b.mp4", "a.mp4")
        val hidden = KeptGallery.listedFiles(listOf(deleted, deleted.copy(filename = "p.png", type = "temp"), deleted.copy(filename = "s.png", subfolder = "x")))
        assertEquals(listOf("a.mp4"), hidden)
        assertEquals(listOf("b.mp4"), names(KeptGallery.withOutputFolder(listOf(job("b.mp4", 200)), listing, hidden.toSet(), ServerInputs::isVideoName)))
    }
}
