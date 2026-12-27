# GoalGuard needs almost no rules of its own.
#
# Every class Android starts by name (activities, services, receivers, the accessibility service) is declared in
# AndroidManifest.xml, and the build keeps those automatically. The app uses no reflection and no serialisation
# library: the laptop link writes and reads its JSON by hand (LaptopLink.kt).
#
# If a release build ever misbehaves where a debug build does not, look here first.

# The source is public, so hiding names gains nothing. Keeping them makes a crash report readable as it is.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable
