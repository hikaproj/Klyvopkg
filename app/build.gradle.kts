import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

fun propString(name: String, default: String): String =
  providers.gradleProperty(name).orNull?.takeIf { it.isNotBlank() } ?: default

fun propBool(name: String, default: Boolean): Boolean =
  providers.gradleProperty(name).orNull?.toBooleanStrictOrNull() ?: default

val customBundleId = propString("appBundleId", "com.hikaproj.app.klyvopkg")
val customVersionCode = propString("appVersionCode", "10000").toIntOrNull() ?: 10000
val customVersionName = propString("appVersionName", "1.0.0")
val buildChannel = propString("buildChannel", "stable")
val includedLangs = propString("includedLanguages", "all")
val customLangUrls = propString("customLanguageUrls", "")

android {
  namespace = "com.example"
  compileSdk { version = release(37) { minorApiLevel = 0 } }

  defaultConfig {
    applicationId = customBundleId
    minSdk = 24
    targetSdk = 37
    versionCode = customVersionCode
    versionName = customVersionName

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField("String", "BUILD_CHANNEL", "\"$buildChannel\"")
    buildConfigField("String", "INCLUDED_LANGUAGES", "\"$includedLangs\"")
    buildConfigField("String", "CUSTOM_LANGUAGE_URLS", "\"${customLangUrls.replace("\"", "\\\"")}\"")
    buildConfigField("boolean", "FEATURE_INSTALLER", propBool("featureInstaller", true).toString())
    buildConfigField("boolean", "FEATURE_APP_MANAGER", propBool("featureAppManager", true).toString())
    buildConfigField("boolean", "FEATURE_WEB_SERVER", propBool("featureWebServer", true).toString())
    buildConfigField("boolean", "FEATURE_ROOT_TOOLS", propBool("featureRootTools", true).toString())
    buildConfigField("boolean", "FEATURE_FILE_MANAGER", propBool("featureFileManager", true).toString())
    buildConfigField("boolean", "FEATURE_SFTP_FTP", propBool("featureSftpFtp", true).toString())
    buildConfigField("boolean", "FEATURE_HARDWARE", propBool("featureHardware", true).toString())
    buildConfigField("boolean", "FEATURE_BENCHMARK", propBool("featureBenchmark", true).toString())
    buildConfigField("boolean", "FEATURE_BROWSER", propBool("featureBrowser", true).toString())
    buildConfigField("boolean", "FEATURE_BROWSER_PLUGINS", propBool("featureBrowserPlugins", true).toString())
    buildConfigField("boolean", "FEATURE_DATA_BACKUP", propBool("featureDataBackup", true).toString())
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1,INDEX.LIST,DEPENDENCIES}"
      excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
    }
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

dependencies {
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.webkit)
  implementation(libs.coil.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  implementation(libs.jsch)
  implementation(libs.commons.net)
  implementation(libs.nanohttpd)
  implementation(libs.bcpkix.jdk18on)

  // Unused template dependencies preserved as comments
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.retrofit)

  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
