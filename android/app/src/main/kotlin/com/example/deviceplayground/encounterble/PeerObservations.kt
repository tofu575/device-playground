package com.example.deviceplayground.encounterble

/** 同じ試行での同一識別子の広告をまとめ、最初と最後の観測時刻を保持する。 */
internal class PeerObservations(private val ownToken: String) {
    data class Peer(val token: String, val firstMs: Long, val lastMs: Long, val count: Int)
    private val observations = mutableMapOf<String, Peer>()
    val peers: Collection<Peer> get() = observations.values

    /** 別の端末の有効な広告だけを試行単位で集計する。 */
    fun receive(token: String, elapsedMs: Long): Peer? {
        if (token == ownToken || elapsedMs < 0) return null
        val old = observations[token]
        val peer = if (old == null) Peer(token, elapsedMs, elapsedMs, 1)
        else Peer(token, minOf(old.firstMs, elapsedMs), maxOf(old.lastMs, elapsedMs), old.count + 1)
        observations[token] = peer
        return peer
    }
}
