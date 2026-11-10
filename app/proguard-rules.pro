# Navigation-Routen werden per kotlinx.serialization serialisiert.
-keepclassmembers @kotlinx.serialization.Serializable class de.blechakte.** {
    *** Companion;
    kotlinx.serialization.KSerializer serializer(...);
}
