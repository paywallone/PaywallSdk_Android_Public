pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        // Optional: a locally built SDK (-PpaywallSdkRepo=/path/to/maven-repo), searched before public-sdk.
        providers.gradleProperty("paywallSdkRepo").orNull?.let { repo ->
            maven {
                name = "LocalPaywallSdk"
                url = uri(repo)
                content { includeGroup("paywall") }
            }
        }
        // Paywall Android SDK from the public-sdk folder of this repository.
        maven {
            name = "PaywallSdk"
            url = uri("../public-sdk")
            content { includeGroup("paywall") }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "paywall-sdk-test-tool"
include(":app")
