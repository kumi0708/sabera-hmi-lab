package dev.saberahmilab.hiddenworld.domain

/** グラスから届いた量と、認識側がパイプから読み取った量を別々に検査する。 */
internal class GlassAudioGate(private val started: Long) {
    private var written = 0L
    private var read = 0L
    private var lastRead = started

    fun written(bytes: Int) {
        require(bytes >= 0)
        written += bytes
    }

    fun observe(unread: Int, now: Long) {
        require(unread >= 0)
        val consumed = written - unread
        if (consumed > read) {
            read = consumed
            lastRead = now
        }
    }

    fun stalled(now: Long) = now - lastRead >= 3500
    fun accepts(now: Long) = read >= 3200 && !stalled(now) // 16 kHz、16 bit の100 ms分
}
