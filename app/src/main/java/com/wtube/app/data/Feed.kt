package com.wtube.app.data

/** Builds the home screen from what the user follows and watches, since there is no account. */
object Feed {
    /**
     * Takes one video from each source in turn, so one busy channel cannot fill the screen.
     * Repeated and already watched videos are skipped.
     */
    fun mix(sources: List<List<Video>>, watched: Set<String>, limit: Int = 60): List<Video> {
        val seen = HashSet(watched)
        val result = ArrayList<Video>()
        val queues = sources.map { ArrayDeque(it) }
        while (result.size < limit && queues.any { it.isNotEmpty() }) {
            for (queue in queues) {
                while (queue.isNotEmpty()) {
                    val video = queue.removeFirst()
                    if (seen.add(video.id)) {
                        result.add(video)
                        break
                    }
                }
                if (result.size == limit) break
            }
        }
        return result
    }
}
