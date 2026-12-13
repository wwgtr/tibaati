# Compose's reflection-free runtime needs no special keeps here beyond the defaults.
-dontwarn org.jetbrains.annotations.**
# The print settings are saved and copied by reading these fields by name.
-keepclassmembers class com.saif.print.Job$Options { public <fields>; }
-repackageclasses ''
-allowaccessmodification
