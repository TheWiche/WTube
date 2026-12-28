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

    /**
     * [fresh] with what has already led the row moved to the back, so that pulling the screen down
     * shows something else even when the answer is the same. [seen] gathers what has led it, and
     * starts over once there is too little left.
     */
    fun turnOver(old: List<Video>, fresh: List<Video>, seen: MutableSet<String>, front: Int = 8): List<Video> {
        val leading = old.take(front).map { it.id }
        seen.addAll(leading)
        if (fresh.count { it.id !in seen } < front) {
            seen.clear()
            seen.addAll(leading)
        }
        return fresh.sortedBy { it.id in seen }
    }
}
