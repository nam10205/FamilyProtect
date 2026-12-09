# WorkManager creates its Room database by reflection (WorkDatabase_Impl.<init>()).
# Without this, R8 removes the constructor and the release build crashes at startup.
-keep class * extends androidx.room.RoomDatabase { <init>(); }
