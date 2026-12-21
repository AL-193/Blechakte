# Lesbare Fehlerberichte: Der Quelltext ist öffentlich, Umbenennen brächte nur unlesbare Programmstellen.
-dontobfuscate
-keepattributes SourceFile,LineNumberTable

# Navigation-Routen werden per kotlinx.serialization serialisiert.
-keepclassmembers @kotlinx.serialization.Serializable class de.blechakte.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
