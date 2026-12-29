plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.compose.compiler)
}

android {
  namespace = "com.example.superframe"
  compileSdk = 36
  defaultConfig {
    applicationId = "com.example.superframe"
    minSdk = 29
    targetSdk = 36
    versionCode = 1
    versionName = "0.1.0"
  }

  val releaseKeystorePath = providers.environmentVariable("SUPERFRAME_KEYSTORE").orNull
  val releaseKeystorePassword = providers.environmentVariable("SUPERFRAME_KEYSTORE_PASSWORD").orNull
  val releaseKeyAlias = providers.environmentVariable("SUPERFRAME_KEY_ALIAS").orNull
  val releaseKeyPassword = providers.environmentVariable("SUPERFRAME_KEY_PASSWORD").orNull

  signingConfigs {
    create("superframeRelease") {
      if (releaseKeystorePath != null && releaseKeystorePassword != null &&
        releaseKeyAlias != null && releaseKeyPassword != null
      ) {
        storeFile = file(releaseKeystorePath)
        storePassword = releaseKeystorePassword
        keyAlias = releaseKeyAlias
        keyPassword = releaseKeyPassword
        storeType = "PKCS12"
        enableV1Signing = true
        enableV2Signing = true
        enableV3Signing = true
        enableV4Signing = false
      }
    }
  }

  buildTypes {
    release {
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      if (releaseKeystorePath != null && releaseKeystorePassword != null &&
        releaseKeyAlias != null && releaseKeyPassword != null
      ) {
        signingConfig = signingConfigs.getByName("superframeRelease")
      }
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    aidl = false
    buildConfig = false
    shaders = false
  }

  packaging {
    resources {
      excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
  }

  externalNativeBuild {
    cmake {
      path = file("src/main/cpp/CMakeLists.txt")
      version = "3.22.1"
    }
  }
}

kotlin {
  jvmToolchain(17)
}

dependencies {
  val composeBom = platform(libs.androidx.compose.bom)
  implementation(composeBom)
  androidTestImplementation(composeBom)

  // Core Android dependencies
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.activity.compose)

  // Arch Components
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.viewmodel.compose)

  // Compose
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.compose.material3)
  // Tooling
  debugImplementation(libs.androidx.compose.ui.tooling)
  // Instrumented tests
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  debugImplementation(libs.androidx.compose.ui.test.manifest)

  // Local tests: jUnit, coroutines, Android runner
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)

  // Instrumented tests: jUnit rules and runners
  androidTestImplementation(libs.androidx.test.core)
  androidTestImplementation(libs.androidx.test.ext.junit)
  androidTestImplementation(libs.androidx.test.runner)
  androidTestImplementation(libs.androidx.test.espresso.core)

  // On-device enhancement runtime. NPU is attempted first at runtime, GPU is the fallback.
  implementation("com.google.ai.edge.litert:litert:2.5.0")
  implementation("com.google.ai.edge.litert:litert-gpu:2.5.0")
  implementation("com.google.ai.edge.litert:litert-npu-runtime-qualcomm:2.5.0")
}
