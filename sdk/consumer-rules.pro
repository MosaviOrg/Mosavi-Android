# ============================================================================
# Note: this project serializes via kotlin-reflect through MoshiUtil + KotlinJsonAdapterFactory / SortKotlinJsonAdapterFactory
# (see MoshiAdapter.kt, MoshiUtils.kt).
# Reflective adapters need the primary constructor, fields and getters/setters all kept,
# so the member wildcard `{ *; }` in the model rules below can't be narrowed to `{ <init>(...); <fields>; }`.
#
# Removed rules (covered by the dependencies' own consumer rules or the default proguard-android-optimize.txt):
#   secp256k1 / Moshi / Retrofit / OkHttp / kotlin.Metadata / kotlin.reflect /
#   enum values-valueOf / native methods / *Annotation* / InnerClasses
# ============================================================================

# ---- Data models: reflective serialization entry points ----
# Migrating from reflective serialization to moshi-kotlin-codegen; neither of these two rules can be removed during the migration.
# See docs/R8-OPTIMIZE/r8-keep-rules-refactor.md for migration progress and measurements.
#
# TODO(remove after migration): `**.model.**` matches all 18 model packages (including pure UI VOs such as toolkit /
# media-preview). The measured size cost of this rule is at most 1.45 MB
# (dex 23.27 MB -> 21.82 MB). Narrowing it requires confirming per package whether it takes part in JSON serialization;
# the risk is silent parse failures at runtime.
-keep class io.mosavi.android.**.model.** { *; }

# TODO(remove after migration): this rule directly cancels out codegen and is why the migration brought no size gain.
# moshi-kotlin-codegen generates, for each @JsonClass(generateAdapter = true) class,
#     -keepnames class <Model>                        # keeps only the class name; members can be optimized by R8
#     -keep class <Model>JsonAdapter { public <init>(Moshi); }
# while this rule freezes the same classes entirely with { *; }, overriding the -keepnames above.
# Result: the more classes are annotated, the wider this rule's scope, and codegen's size gain stays zero (performance gains are unaffected).
#
# Prerequisite for removal: no @JsonClass(generateAdapter = false) left in the project. Those still use the reflective adapter
# and rely on this rule to keep members. Check with:
#     grep -rn "generateAdapter = false" --include="*.kt" . | grep -v /build/
-keep @com.squareup.moshi.JsonClass class * { *; }
-keep @androidx.annotation.Keep class * { *; }

# ---- TypeToken: reflective generic type arguments ----
# MoshiUtil.getAdapter() is inline + reified, so its `object : TypeToken<T>() {}`
# is inlined into every caller's package; the rule therefore can't be restricted by package.
# TypeToken.getType reads the type arguments via javaClass.genericSuperclass, and R8 full mode
# strips generic signatures of classes that aren't kept. Without keeping the anonymous subclass it degrades to a raw Class,
# throwing IllegalArgumentException("missing type parameter") at runtime, which breaks config parsing,
# leaves BASE_URL uninitialized, and makes every network request fail.
-keepattributes Signature
-keep,allowobfuscation class * extends io.mosavi.android.sdk.util.TypeToken

# ---- secp256k1 ----
# The AAR's own rules only cover fr.acinq.secp256k1.jni.**, but libsecp256k1-jni.so also hardcodes
# fr/acinq/secp256k1/Secp256k1Exception (thrown on native error paths), which isn't in the jni package.
-keep class fr.acinq.secp256k1.Secp256k1Exception { *; }

# ---- JNA: transitive dependency of lazysodium-android (NIP-44 encryption) ----
# Don't narrow this to "keep only Structure / Library / Callback subclasses".
# JNA's native layer (Native.initIDs) looks up field IDs of com.sun.jna's own classes by name via JNI,
# e.g. Pointer.peer. R8 can't see these references at all, and finding no com.sun.jna in the sources proves nothing.
# Narrowing causes UnsatisfiedLinkError: Can't obtain peer field ID for class com.sun.jna.Pointer
# -> Native class init fails -> NoClassDefFoundError -> the encryption interceptor crashes.
-keep class com.sun.jna.** { *; }
-keep class * extends com.sun.jna.Structure { *; }
-keep class * implements com.sun.jna.Library { *; }
-keep class * implements com.sun.jna.Callback { *; }
-dontwarn com.sun.jna.**
-dontwarn java.awt.**

# ---- Missing class warnings: the former -ignorewarnings swallowed app-wide warnings; now declared one by one ----
-dontwarn org.jetbrains.annotations.**
