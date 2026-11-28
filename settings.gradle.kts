pluginManagement {
 repositories {
  if(providers.gradleProperty("localMavenBridge").orNull=="true") {
   maven { url=uri("http://127.0.0.1:8765/google"); isAllowInsecureProtocol=true }
   maven { url=uri("http://127.0.0.1:8765/central"); isAllowInsecureProtocol=true }
   maven { url=uri("http://127.0.0.1:8765/plugins"); isAllowInsecureProtocol=true }
  } else { google(); mavenCentral(); gradlePluginPortal() }
 }
}
dependencyResolutionManagement {
 repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
 repositories {
  if(providers.gradleProperty("localMavenBridge").orNull=="true") {
   maven { url=uri("../adb-local-deps"); content { includeGroupByRegex("com[.]github[.]MuntashirAkon.*"); includeGroup("org.conscrypt"); includeGroup("org.bouncycastle") } }
  } else {
   maven { url=uri("https://jitpack.io"); content { includeGroupByRegex("com[.]github[.]MuntashirAkon.*") } }
  }
  if(providers.gradleProperty("localMavenBridge").orNull=="true") {
   maven { url=uri("../shizuku-deps"); content { includeGroup("dev.rikka.shizuku") } }
  }
  if(providers.gradleProperty("localMavenBridge").orNull=="true") {
   maven { url=uri("http://127.0.0.1:8765/google"); isAllowInsecureProtocol=true }
   maven { url=uri("http://127.0.0.1:8765/central"); isAllowInsecureProtocol=true }
  } else { google(); mavenCentral() }
 }
}
rootProject.name = "FocusWord"
include(":app")
