package io.github.geethagee02.panelkiosk.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [EventEntity::class], version = 1, exportSchema = true)
abstract class PanelDatabase : RoomDatabase() {
    abstract fun eventDao(): EventDao

    companion object {
        fun create(context: Context): PanelDatabase =
            Room.databaseBuilder(context, PanelDatabase::class.java, "panelkiosk.db").build()
    }
}
