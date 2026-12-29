package com.vincentb.fidely.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(entities = [LoyaltyCard::class, CardUse::class, Ticket::class], version = 6, exportSchema = false)
abstract class AppDatabase : RoomDatabase() {
    abstract fun cardDao(): CardDao

    companion object {
        /** v2 : suivi des consultations (tri « les plus utilisées » / « récemment consultées »). */
        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN useCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE cards ADD COLUMN lastUsedAt INTEGER")
            }
        }

        /** v3 : cartes et billets temporaires, avec l'historique de leurs utilisations. */
        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN type TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN total INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN remaining INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN expiresOn INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN archivedAt INTEGER")
                db.execSQL("ALTER TABLE cards ADD COLUMN keepExpired INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS card_uses (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cardId INTEGER NOT NULL, " +
                        "amount INTEGER NOT NULL, usedAt INTEGER NOT NULL, " +
                        "FOREIGN KEY(cardId) REFERENCES cards(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_card_uses_cardId ON card_uses (cardId)")
            }
        }

        /** v4 : devise du montant et type saisi librement. */
        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN currency TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN customType TEXT")
            }
        }

        /** v5 : cartes épinglées. */
        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN pinned INTEGER NOT NULL DEFAULT 0")
            }
        }

        /** v6 : plusieurs billets sur une même carte temporaire, et description d'un billet. */
        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE cards ADD COLUMN description TEXT")
                db.execSQL("ALTER TABLE cards ADD COLUMN ticketCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS tickets (" +
                        "id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, cardId INTEGER NOT NULL, " +
                        "position INTEGER NOT NULL, code TEXT NOT NULL, format TEXT NOT NULL, label TEXT, " +
                        "groupName TEXT, description TEXT, expiresOn INTEGER, usedAt INTEGER, " +
                        "FOREIGN KEY(cardId) REFERENCES cards(id) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_tickets_cardId ON tickets (cardId)")
            }
        }

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "cartes.db"
            )
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6)
                .build().also { instance = it }
        }
    }
}
