import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.SocketException
import org.gradle.api.provider.ValueSource
import org.gradle.api.provider.ValueSourceParameters

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android") version "2.2.10"
    id("androidx.navigation.safeargs.kotlin") version "2.7.5"
}

// Recheck the PC's USB tethering address on every build, including configuration-cache hits.
abstract class UsbTetherHost : ValueSource<String, ValueSourceParameters.None> {
    override fun obtain(): String? {
        try {
            val interfaces = NetworkInterface.getNetworkInterfaces()?.asSequence() ?: return null
            return interfaces.filter { adapter ->
                val name = adapter.displayName.orEmpty()
                adapter.isUp && (name.contains("Remote NDIS", ignoreCase = true) ||
                    name.contains("RNDIS", ignoreCase = true))
            }.flatMap { it.inetAddresses.asSequence() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .singleOrNull()?.hostAddress
        } catch (_: SocketException) {
            return null
        }
    }
}

val usbTetherHost = providers.of(UsbTetherHost::class) {}

android {
    namespace = "com.example.rental_property_management_app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.rental_property_management_app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "USB_TETHER_HOST", "\"\"")
    }

    buildTypes {
        debug {
            val host = usbTetherHost.orNull.orEmpty()
            buildConfigField("String", "USB_TETHER_HOST", "\"$host\"")
        }
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    
    kotlinOptions {
        jvmTarget = "17"
    }
    
    buildFeatures {
        viewBinding = true
        // Không enable dataBinding
        dataBinding = false
        buildConfig = true
    }
    
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            excludes += "/META-INF/versions/9/OSGI-INF/MANIFEST.MF"
            excludes += "/META-INF/LICENSE.md"
            excludes += "/META-INF/LICENSE-notice.md"
            excludes += "/META-INF/NOTICE.md"
            excludes += "/META-INF/DEPENDENCIES"
        }
    }
}

dependencies {
    // Core Android
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    
    // Material Design
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.constraintlayout:constraintlayout:2.1.4")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    
    // Navigation Component
    implementation("androidx.navigation:navigation-fragment-ktx:2.7.6")
    implementation("androidx.navigation:navigation-ui-ktx:2.7.6")
    
    // Lifecycle components (ViewModel, LiveData)
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-livedata-ktx:2.7.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.7.0")
    
    // Kotlin Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.7.3")
    
    // Retrofit for API calls, QR scanning & Chip CCCD NFC (ICAO 9303)
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0") {
        isTransitive = false
    }
    implementation("org.jmrtd:jmrtd:0.8.11")
    implementation("net.sf.scuba:scuba-sc-android:0.1.2")
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    
    // Activity KTX for viewModels()
    implementation("androidx.activity:activity-ktx:1.8.2")
    implementation("androidx.fragment:fragment-ktx:1.6.2")
    
    // DataStore for secure storage
    implementation("androidx.datastore:datastore-preferences:1.0.0")
    
    // Testing
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test.ext:junit:1.1.5")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.5.1")
}
