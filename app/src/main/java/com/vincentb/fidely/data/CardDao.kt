package com.vincentb.fidely.data

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface CardDao {
    @Query("SELECT * FROM cards ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<LoyaltyCard>>

    @Query("SELECT * FROM cards ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<LoyaltyCard>

    @Query("SELECT * FROM cards WHERE id = :id")
    fun observeById(id: Long): Flow<LoyaltyCard?>

    @Query("SELECT * FROM cards WHERE id = :id")
    suspend fun getById(id: Long): LoyaltyCard?

    /** Enregistre une consultation de la carte (ouverture de l'écran de détail). */
    @Query("UPDATE cards SET useCount = useCount + 1, lastUsedAt = :now WHERE id = :id")
    suspend fun markUsed(id: Long, now: Long)

    @Insert
    suspend fun insert(card: LoyaltyCard): Long

    @Update
    suspend fun update(card: LoyaltyCard)

    @Delete
    suspend fun delete(card: LoyaltyCard)
}
