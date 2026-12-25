// SPDX-FileCopyrightText: 2026 P-Dog1873 and contributors
// SPDX-License-Identifier: GPL-3.0-or-later

plugins {
	id("com.android.library")
}

// AIDL interface of OsmAnd, copied unchanged from the r5.4 branch (OsmAnd-api, GPLv3).
android {
	namespace = "net.osmand.aidlapi"
	compileSdk = 36
	defaultConfig {
		minSdk = 26
	}
	buildFeatures {
		aidl = true
	}
	compileOptions {
		sourceCompatibility = JavaVersion.VERSION_17
		targetCompatibility = JavaVersion.VERSION_17
	}
}

dependencies {
	implementation("androidx.annotation:annotation:1.9.1")
}
