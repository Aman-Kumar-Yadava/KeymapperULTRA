package com.example.data

import com.example.data.local.KeyForgeDao
import com.example.data.local.toDomain
import com.example.data.local.toEntity
import com.example.data.model.GameEntry
import com.example.data.model.KeyNode
import com.example.data.model.KeymapProfile
import com.example.data.model.PresetTemplate
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class KeyForgeRepository(
    private val dao: KeyForgeDao,
    val appsRepository: InstalledAppsRepository
) {
    val gamesFlow: Flow<List<GameEntry>> = dao.observeGames().map { list ->
        list.map { it.toDomain() }
    }

    val allProfilesFlow: Flow<List<KeymapProfile>> = dao.observeAllProfiles().map { list ->
        list.map { it.toDomain() }
    }

    fun observeProfilesForGame(packageName: String): Flow<List<KeymapProfile>> =
        dao.observeProfilesForGame(packageName).map { list -> list.map { it.toDomain() } }

    fun observeNodesForProfile(profileId: Long): Flow<List<KeyNode>> =
        dao.observeNodesForProfile(profileId).map { list -> list.map { it.toDomain() } }

    suspend fun getProfileWithNodes(profileId: Long): KeymapProfile? {
        val profile = dao.getProfileById(profileId) ?: return null
        val nodes = dao.getNodesForProfile(profileId).map { it.toDomain() }
        return profile.toDomain(nodes)
    }

    suspend fun getActiveProfileForGame(packageName: String): KeymapProfile? {
        val game = dao.getGameByPackage(packageName) ?: return null
        if (game.activeProfileId > 0L) {
            return getProfileWithNodes(game.activeProfileId)
        }
        return null
    }

    suspend fun addGameWithDefaultProfile(
        packageName: String,
        displayName: String,
        category: String = "Action / Shooter"
    ): Long {
        val existing = dao.getGameByPackage(packageName)
        if (existing != null && existing.activeProfileId > 0L) {
            return existing.activeProfileId
        }
        val template = PresetTemplates.bestTemplateForPackage(packageName)
        val profileId = dao.insertProfile(
            KeymapProfile(
                gamePackageName = packageName,
                name = "${template.title}",
                description = template.description,
                isActive = true
            ).toEntity()
        )
        dao.insertNodes(template.nodes.map { it.toEntity(profileIdOverride = profileId) })
        dao.upsertGame(
            GameEntry(
                packageName = packageName,
                displayName = displayName,
                category = category,
                lastPlayedAt = System.currentTimeMillis(),
                activeProfileId = profileId,
                isFavorite = false
            ).toEntity()
        )
        return profileId
    }

    suspend fun removeGame(packageName: String) {
        dao.deleteGame(packageName)
    }

    suspend fun markGameLaunched(packageName: String) {
        dao.updateLastPlayed(packageName, System.currentTimeMillis())
    }

    suspend fun setActiveProfile(packageName: String, profileId: Long) {
        dao.setActiveProfileFlag(packageName, profileId)
        dao.updateActiveProfile(packageName, profileId)
    }

    suspend fun saveProfileNodes(
        profileId: Long,
        nodes: List<KeyNode>,
        overlayOpacity: Float? = null,
        showKeyLabels: Boolean? = null
    ) {
        dao.replaceNodesForProfile(profileId, nodes.map { it.toEntity(profileId) })
        val current = dao.getProfileById(profileId) ?: return
        dao.updateProfile(
            current.copy(
                updatedAt = System.currentTimeMillis(),
                overlayOpacity = overlayOpacity ?: current.overlayOpacity,
                showKeyLabels = showKeyLabels ?: current.showKeyLabels
            )
        )
    }

    suspend fun createProfileFromTemplate(
        gamePackageName: String,
        template: PresetTemplate,
        customName: String? = null
    ): Long {
        val profileId = dao.insertProfile(
            KeymapProfile(
                gamePackageName = gamePackageName,
                name = customName ?: template.title,
                description = template.description,
                isActive = false
            ).toEntity()
        )
        dao.insertNodes(template.nodes.map { it.toEntity(profileId) })
        return profileId
    }

    suspend fun createBlankProfile(gamePackageName: String, name: String): Long {
        val profileId = dao.insertProfile(
            KeymapProfile(
                gamePackageName = gamePackageName,
                name = name,
                description = "Custom keymap layout",
                isActive = false
            ).toEntity()
        )
        return profileId
    }

    suspend fun importProfileJson(json: String, targetPackageName: String?): Result<Long> {
        return ProfileSerializer.importFromJson(json, targetPackageName).mapCatching { parsed ->
            val profileId = dao.insertProfile(parsed.toEntity().copy(id = 0L, isActive = false))
            dao.insertNodes(parsed.nodes.map { it.toEntity(profileId) })
            profileId
        }
    }

    suspend fun exportProfileJson(profileId: Long): Result<String> {
        return runCatching {
            val profile = getProfileWithNodes(profileId)
                ?: throw IllegalStateException("Profile not found")
            ProfileSerializer.exportToJson(profile)
        }
    }

    suspend fun deleteProfile(profileId: Long) {
        dao.deleteProfileById(profileId)
    }

    suspend fun toggleFavorite(game: GameEntry) {
        dao.upsertGame(game.copy(isFavorite = !game.isFavorite).toEntity())
    }
}
