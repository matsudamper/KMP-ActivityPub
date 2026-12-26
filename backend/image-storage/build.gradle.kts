plugins {
    alias(libs.plugins.kotlin.jvm)
}

dependencies {
    api(project(":shared"))
    implementation(project(":backend:oidc"))
    implementation(libs.aws.s3)
    implementation(libs.aws.sts)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okhttp)
}

kotlin {
    jvmToolchain(25)
}
