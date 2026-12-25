plugins {
	id("com.android.application")
	id("org.jetbrains.kotlin.android")
}

android {
	namespace = "io.github.p_dog1873.konvoi"
	compileSdk = 36
	defaultConfig {
		applicationId = "io.github.p_dog1873.konvoi"
		minSdk = 26
		targetSdk = 34
		versionCode = 7
		versionName = "0.7"
	}
	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_17
		targetCompatibility = JavaVersion.VERSION_17
	}
	kotlinOptions {
		jvmTarget = "17"
	}
}

dependencies {
	implementation(project(":osmand-api"))
	testImplementation("junit:junit:4.13.2")
}
