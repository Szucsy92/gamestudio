pluginManagement { repositories { google(); mavenCentral(); gradlePluginPortal() } }
dependencyResolutionManagement { repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS); repositories { google(); mavenCentral() } }
rootProject.name = "GameStudio"
include(":app")
// a játék beépítése (forrás-átalakító, a build része): gamegen/
include(":gamegen")
