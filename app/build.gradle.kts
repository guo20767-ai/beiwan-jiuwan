plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
android {
 namespace = "com.focusword.app"
 compileSdk = 35
 buildToolsVersion = "35.0.0"
 defaultConfig { applicationId = "com.focusword.app"; minSdk = 26; targetSdk = 35; versionCode = 31; versionName = "0.2.28"; testInstrumentationRunner = "com.focusword.app.ComponentSmokeInstrumentation" }
 buildFeatures { compose = true; aidl = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 kotlinOptions { jvmTarget = "17" }
}
val replacementSpake2 = providers.gradleProperty("spake2ReplacementAar").orNull
dependencies {
 implementation("com.github.MuntashirAkon:libadb-android:3.1.1") {
  exclude(group = "androidx.annotation", module = "annotation")
  if (replacementSpake2 != null) exclude(group = "com.github.MuntashirAkon.spake2-java", module = "spake2-android")
 }
 if (replacementSpake2 != null) implementation(files(replacementSpake2))
 implementation("org.conscrypt:conscrypt-android:2.5.3")
 implementation("org.bouncycastle:bcprov-jdk15to18:1.81")
 implementation("dev.rikka.shizuku:provider:13.1.5")
 implementation("dev.rikka.shizuku:api:13.1.5")
 implementation(platform("androidx.compose:compose-bom:2024.09.03"))
 implementation("androidx.activity:activity-compose:1.9.3")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.ui:ui")
 implementation("androidx.compose.ui:ui-tooling-preview")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
 implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
 implementation("androidx.work:work-runtime-ktx:2.9.1")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
 testImplementation("junit:junit:4.13.2")
 testImplementation("org.json:json:20240303")
 debugImplementation("androidx.compose.ui:ui-tooling")
}

tasks.withType<org.gradle.api.tasks.testing.Test>().configureEach {
 systemProperty("focusword.resources",file("src/main/res").absolutePath)
}
