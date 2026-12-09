// Maven Central 会对 CI 的共享出口 IP 限流（HTTP 429），冷启动时很容易整批依赖拉取失败。
// 这里把 Google 托管的 Maven Central 官方镜像放在最前兜底；镜像缺件时仍会回落到 mavenCentral()，
// 不改变任何依赖坐标，本机开发也只是多一次镜像查询（命中即返回）。
pluginManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        google()
        mavenCentral()
        exclusiveContent {
            forRepository { maven("https://jitpack.io") }
            filter { includeModule("com.github.Dimezis", "BlurView") }
        }
    }
}

rootProject.name = "Fluly"
include(":app")
include(":ui-kit")
include(":watchface-editor")
include(":watchface-store-client")
include(":watchface-store")
include(":agent")
include(":watchface-core")
include(":watchface-runtime")
include(":studio")
