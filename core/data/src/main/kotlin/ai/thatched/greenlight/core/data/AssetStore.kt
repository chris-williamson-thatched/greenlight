package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AssetInfo

/** Where opened models and their load times are kept between sessions. */
interface AssetStore {
    suspend fun get(sha256: String): AssetInfo?

    suspend fun upsert(asset: AssetInfo)

    suspend fun recent(limit: Int): List<AssetInfo>
}
