pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven { url = uri("https://jitpack.io") }
    }
}

rootProject.name = "StreamCloud"
include(":app")
include(":wear")
include(":meetune-tv")
project(":meetune-tv").projectDir = file("streamcloudYTTV/meetune")

// Embedded phone YouTube modules. Upstream attribution is in streamcloudYT/README.md.
mapOf(
    "streamcloudYT" to "mobile",
    "common" to "common",
    "sharedutils" to "sharedutils",
    "mediaserviceinterfaces" to "mediaserviceinterfaces",
    "youtubeapi" to "youtubeapi",
    "sabr-media3" to "sabr-media3",
    "doubletapplayerview-media3" to "doubletapplayerview-media3",
    "slidableactivity" to "slidableactivity",
    "filepicker-lib" to "filepicker-lib",
    "appupdatechecker2" to "appupdatechecker2",
).forEach { (name, directory) ->
    include(":$name")
    project(":$name").projectDir = file("streamcloudYT/$directory")
}
