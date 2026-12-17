pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
        maven("https://jitpack.io")
    }
    resolutionStrategy {
        eachPlugin {
            if (requested.id.id == "com.xiaojinzi.kcomponent.plugin") {
                useModule("com.github.xiaojinzi123.KComponent:kcomponent-plugin:v2.2.1")
            }
        }
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven("https://jitpack.io")
    }
}
rootProject.name = "Mosavi-Android"
include(":app")
include(":login")
include(":base")
include(":conversation")
include(":interface")
include(":contact")
include(":resource")
include(":my")
include(":sdk")
include(":toolkit")
include(":search")
include(":media-preview")
include(":call")
include(":moments")


include(":team")
