package me.rerere.rikkahub.ui.pages.setting

internal class AboutBuildInfo(buildType: String, applicationId: String) {
    val isGlassBuild = buildType == "debug" || buildType == "glassRelease"
    val details = "BuildType: $buildType\napplicationId: $applicationId"
}
