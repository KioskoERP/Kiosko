pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "Kiosko"
include(":app", ":core:shared", ":apps:bootik", ":apps:zipple", ":apps:naxa-services", ":apps:cotiz", ":apps:loyable", ":apps:naxa-hotel")
