plugins {
    id("qupath-conventions")
}

qupathExtension {
    name = "qupath-extension-spatial-tools"
    group = "qupath.ext.spatialtools"
    version = "0.1.0-SNAPSHOT"
    description = "Toolkit bridging spatial omics coordinates and histology in QuPath."
    automaticModule = "qupath.ext.spatialtools"
}

dependencies {
    implementation(libs.bundles.qupath)
    implementation(libs.qupath.fxtras)
    testImplementation(libs.junit)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.test {
    useJUnitPlatform()
}
