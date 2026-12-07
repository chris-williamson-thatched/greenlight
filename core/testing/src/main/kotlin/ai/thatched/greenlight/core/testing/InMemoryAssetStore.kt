package ai.thatched.greenlight.core.testing

import ai.thatched.greenlight.core.model.AssetInfo

/** Map-backed store with the same contract as the Room store (latest upsert first). */
class InMemoryAssetStore {
    private val rows = LinkedHashMap<String, AssetInfo>()

    fun get(sha256: String): AssetInfo? = rows[sha256]

    fun upsert(asset: AssetInfo) {
        rows.remove(asset.sha256)
        rows[asset.sha256] = asset
    }

    fun recent(limit: Int): List<AssetInfo> = rows.values.reversed().take(limit)
}
