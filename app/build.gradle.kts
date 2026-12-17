import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import com.android.build.api.variant.ResValue
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.project.starter.easylauncher.filter.ChromeLikeFilter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.TimeZone

plugins {
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.component.plugin)
    alias(libs.plugins.jetbrainsKotlinAndroid)
    alias(libs.plugins.ksp)
    alias(libs.plugins.iconBadge)
    id("kotlin-parcelize")
}

data class VersionInfo(
    val versionCode: Int, val versionName: String, val forceUpdate: Boolean, val packageName: String
)

/** Reads the version history; the last entry is the current build version. */
fun loadVersions(fileName: String): List<VersionInfo> {
    val file = rootProject.file(fileName)
    if (!file.exists()) error("❌ File not found: ${file.absolutePath}")
    return Gson().fromJson(file.readText(), object : TypeToken<List<VersionInfo>>() {}.type)
}

/** versionCodes marked as force-update in the version history, comma-separated, injected into BuildConfig for App.checkVersions. */
fun forceUpdateVersionCodes(list: List<VersionInfo>): String =
    list.filter { it.forceUpdate }.map { it.versionCode }.sorted().joinToString(",")

val versions = loadVersions("versions.json")
val buildInfo = versions.last()
println("buildInfo=$buildInfo")

/** Optional build configuration read from Gradle properties (e.g. ~/.gradle/gradle.properties); empty when unset. */
fun configValue(name: String): String = (project.findProperty(name) as String?).orEmpty()

fun runCommand(command: String): String {
    val fullCommand = "export DEVELOPER_DIR=/Library/Developer/CommandLineTools && $command"
    val processBuilder = ProcessBuilder("/bin/bash", "-c", fullCommand)
        .directory(rootProject.projectDir)
        .redirectErrorStream(true)
    processBuilder.environment().remove("GIT_DIR")
    processBuilder.environment().remove("GIT_WORK_TREE")
    val process = processBuilder.start()
    return process.inputStream.bufferedReader().use { it.readText() }.trim()
}

val branchName = runCommand("git symbolic-ref --short -q HEAD")

val commitHash = runCommand("git rev-parse HEAD")

// Placeholder application ID; set mosavi.applicationId to build with your own
val appId = configValue("mosavi.applicationId").ifEmpty { "com.example.mosavi" }

// Google services are only applied when a Firebase config is provided locally.
if (file("google-services.json").exists()) {
    apply(plugin = "com.google.gms.google-services")
}

android {
    namespace = "io.mosavi.android"
    compileSdk = 36

    packaging {
        jniLibs {
            excludes += "**/librtmp-jni.so"
        }
    }

    buildFeatures {
        buildConfig = true
        viewBinding = true
    }
    defaultConfig {
        applicationId = appId
        versionCode = buildInfo.versionCode
        versionName = buildInfo.versionName
        minSdk = 26
        targetSdk = 36

        renderscriptTargetApi = 26
        renderscriptSupportModeEnabled = true

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        setProperty(
            "archivesBaseName",
            "${appId}-v${buildInfo.versionName}_${buildInfo.versionCode}-${branchName}"
        )
        ndk {
            abiFilters.addAll(listOf("arm64-v8a"))
        }
        // BUILD_INFO is injected per variant in androidComponents.onVariants
        resValue("string", "APP_SCHEME", "mosavi")
        resValue("string", "NOSTR_SCHEME", "nostr")
        resValue("string", "BUILD_BRANCH", branchName)
        resValue("string", "BUILD_COMMIT_HASH", commitHash)
        buildConfigField("String", "EVENT_RULE_KEY", "\"${configValue("mosavi.eventRuleKey")}\"")
        buildConfigField("String", "BOT_PUB_KEY", "\"${configValue("mosavi.botPubkey")}\"")
        buildConfigField("String", "CALL_PUB_KEY", "\"${configValue("mosavi.callPubkey")}\"")
        // AppName for the UA, injected into MossSDK via Config
        buildConfigField("String", "APP_NAME", "\"Mosavi\"")
        buildConfigField("String", "CROWDIN_DIST_HASH", "\"${configValue("mosavi.crowdinDistHash")}\"")
        buildConfigField(
            "String", "FORCE_UPDATE_VERSION_CODES", "\"${forceUpdateVersionCodes(versions)}\""
        )
    }

    packaging {
        resources {
            excludes.addAll(
                arrayListOf(
                    "META-INF/CONTRIBUTORS.md",
                    "META-INF/LICENSE.md",
                )
            )
            jniLibs.pickFirsts.add("lib/**/libc++_shared.so")
        }
    }

    buildTypes {
        getByName("debug") {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"
            )
            manifestPlaceholders["isDebuggable"] = "true"
            // Trusts user-installed certificates so traffic can be inspected
            manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config_debug"
        }

        getByName("release") {
            manifestPlaceholders["isDebuggable"] = "false"
            manifestPlaceholders["networkSecurityConfig"] = "@xml/network_security_config_prod"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    lint {
        baseline = file("lint-baseline.xml")
    }

    tasks.register<Exec>("checkDupResources") {
        description = "Detects duplicate resource names across modules"
        commandLine(
            "bash",
            "${rootProject.projectDir}/scripts/check_dup_resources.sh",
            "${rootProject.projectDir}"
        )
    }

    tasks.matching {
        it.name.startsWith("preBuild")
    }.configureEach {
        dependsOn("checkDupResources")
    }
}

/**
 * Adds android:screenOrientation="portrait" to every <activity> in the merged manifest that doesn't declare an orientation.
 *
 * Uses AGP's Artifacts API instead of editing the intermediates directory by hand: input/output paths are injected by AGP,
 * so this doesn't depend on the internal intermediates layout (AGP 8.x added a task-name directory under the variant directory;
 * the old code hard-coded the path, so exists() was always false and the fallback walkTopDown rewrote an arbitrary manifest --
 * building one variant actually rewrote another variant's manifest, so only some builds were locked to portrait).
 *
 * Note: starting with targetSdk 36, screens with smallest width >= 600dp (tablets / unfolded foldables) ignore screenOrientation,
 * so this task only takes effect on phone-sized screens.
 */
abstract class ForcePortraitManifestTask : DefaultTask() {

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @get:OutputFile
    abstract val updatedManifest: RegularFileProperty

    @TaskAction
    fun forcePortrait() {
        // (?=[\s/>]) excludes <activity-alias>: it doesn't support android:screenOrientation.
        // Without the lookahead, [^>]*? swallows "-alias ..." and injects the attribute into an
        // <activity-alias>, which doesn't support it (aapt2 doesn't complain, so it goes unnoticed).
        // No variant has an alias now, but that depends on third-party libraries, so the lookahead must stay.
        val activityRegex = Regex("""<activity(?=[\s/>])([^>]*?)(/?>)""")
        var patched = 0
        var kept = 0
        val content = mergedManifest.get().asFile.readText(Charsets.UTF_8)
        val result = activityRegex.replace(content) { matchResult ->
            val tagContent = matchResult.groupValues[1]
            val selfClosing = matchResult.groupValues[2] // `>` or `/>`
            if (tagContent.contains("android:screenOrientation=")) {
                kept++
                matchResult.value
            } else {
                patched++
                """<activity$tagContent android:screenOrientation="portrait"$selfClosing"""
            }
        }
        // Self-check before writing to disk: if the regex boundary above is ever widened, this fails immediately and no
        // invalid manifest (which aapt2 accepts) is left on disk. This output goes straight into the user APK with no other safety net.
        val badAlias = Regex("""<activity-alias(?=[\s/>])[^>]*?android:screenOrientation""")
            .findAll(result).count()
        check(badAlias == 0) { "screenOrientation injected into <activity-alias> at $badAlias place(s)" }

        updatedManifest.get().asFile.writeText(result, Charsets.UTF_8)
        logger.lifecycle("[forcePortrait] $name: patched=$patched kept=$kept")
    }
}

androidComponents {
    onVariants { variant ->
        val variantSuffix = variant.name.replaceFirstChar { it.uppercase() }

        val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss")
        dateFormat.timeZone = TimeZone.getTimeZone("UTC")
        val buildTime = dateFormat.format(Date())
        variant.resValues.put(
            variant.makeResValueKey("string", "BUILD_INFO"),
            ResValue("versionName:${buildInfo.versionName}\\nversionCode:${buildInfo.versionCode}\\nbranchName:${branchName}\\ncommitHash:${commitHash}\\nbuildTime:${buildTime} UTC")
        )

        val taskName = "forcePortrait" + variantSuffix + "Manifest"
        val forcePortrait = tasks.register(taskName, ForcePortraitManifestTask::class.java)
        variant.artifacts.use(forcePortrait)
            .wiredWithFiles(
                ForcePortraitManifestTask::mergedManifest,
                ForcePortraitManifestTask::updatedManifest,
            )
            .toTransform(SingleArtifact.MERGED_MANIFEST)
    }
}

easylauncher {  // Marks the launcher icon of debug builds
    variants.register("debug") {
        setFilters(
            chromeLike(
                label = "Debug",
                gravity = ChromeLikeFilter.Gravity.TOP,
                labelPadding = 16,
                ribbonColor = "#FA9550"
            )
        )
    }
    variants.register("release") {
        enabled = false
    }
}

ksp {
    arg("ModuleName", "app")
}

kotlin {
    compilerOptions {
        jvmTarget = org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11
    }
}

// Stream log is compiled against kotlinx-datetime 0.6; Coil 3.4 pulls in 0.7.1, which removed Instant/Clock, so use the official compat package to support both
configurations.configureEach {
    resolutionStrategy.dependencySubstitution {
        substitute(module("org.jetbrains.kotlinx:kotlinx-datetime"))
            .using(module("org.jetbrains.kotlinx:kotlinx-datetime:${libs.versions.kotlinxDatetimeCompat.get()}"))
    }
}

dependencies {

    ksp(libs.router.ksp)
    api(libs.androidx.splash)
    api(project(":login"))
    api(project(":conversation"))
    api(project(":contact"))
    api(project(":my"))
    api(project(":call"))
    api(project(":moments"))
    api(project(":team"))

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}

