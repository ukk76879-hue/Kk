# R8 (release). Manifest components, Room *_Impl and DataStore are kept by AGP/library rules.
# Keep enum names used as stored values (Room columns, DataStore, legacy export format).
-keepclassmembers enum com.grit.app.nativepreview.data.** { <fields>; public static **[] values(); public static ** valueOf(java.lang.String); }
