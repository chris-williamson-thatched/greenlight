package ai.thatched.greenlight.core.data

import ai.thatched.greenlight.core.model.AssetInfo
import ai.thatched.greenlight.core.model.GlbMetadata
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Upsert

@Entity(tableName = "assets")
data class AssetEntity(
    @PrimaryKey val sha256: String,
    val name: String,
    val path: String,
    val sizeBytes: Long,
    val triangles: Long,
    val meshes: Int,
    val nodes: Int,
    val generator: String?,
    val copyright: String?,
    val licence: String?,
    val extensionsUsed: String,
    val extensionsRequired: String,
    val lastLoadMs: Long?,
    val coldLoadMs: Long?,
    val openedAt: Long
)

@Dao
interface AssetDao {
    @Query("SELECT * FROM assets WHERE sha256 = :sha256")
    suspend fun get(sha256: String): AssetEntity?

    @Upsert
    suspend fun upsert(entity: AssetEntity)

    @Query("SELECT * FROM assets ORDER BY openedAt DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<AssetEntity>
}

@Database(entities = [AssetEntity::class], version = 1, exportSchema = false)
abstract class GreenlightDatabase : RoomDatabase() {
    abstract fun assets(): AssetDao
}

/** Room-backed [AssetStore]. Mapping lives in [AssetMapping] so it is unit-tested without a device. */
class RoomAssetStore(
    private val dao: AssetDao,
    private val now: () -> Long = System::currentTimeMillis
) : AssetStore {
    override suspend fun get(sha256: String): AssetInfo? = dao.get(sha256)?.let(AssetMapping::toModel)

    override suspend fun upsert(asset: AssetInfo) = dao.upsert(AssetMapping.toEntity(asset, now()))

    override suspend fun recent(limit: Int): List<AssetInfo> = dao.recent(limit).map(AssetMapping::toModel)
}

object AssetMapping {
    private const val SEP = ","

    fun toEntity(a: AssetInfo, openedAt: Long) = AssetEntity(
        sha256 = a.sha256,
        name = a.name,
        path = a.path,
        sizeBytes = a.sizeBytes,
        triangles = a.metadata.triangleCount,
        meshes = a.metadata.meshCount,
        nodes = a.metadata.nodeCount,
        generator = a.metadata.generator,
        copyright = a.metadata.copyright,
        licence = a.metadata.licence,
        extensionsUsed = a.metadata.extensionsUsed.joinToString(SEP),
        extensionsRequired = a.metadata.extensionsRequired.joinToString(SEP),
        lastLoadMs = a.lastLoadMs,
        coldLoadMs = a.coldLoadMs,
        openedAt = openedAt
    )

    fun toModel(e: AssetEntity) = AssetInfo(
        name = e.name,
        path = e.path,
        sizeBytes = e.sizeBytes,
        sha256 = e.sha256,
        metadata =
        GlbMetadata(
            generator = e.generator,
            copyright = e.copyright,
            licence = e.licence,
            triangleCount = e.triangles,
            meshCount = e.meshes,
            nodeCount = e.nodes,
            extensionsUsed = split(e.extensionsUsed),
            extensionsRequired = split(e.extensionsRequired)
        ),
        lastLoadMs = e.lastLoadMs,
        coldLoadMs = e.coldLoadMs
    )

    private fun split(s: String) = if (s.isEmpty()) emptyList() else s.split(SEP)
}
