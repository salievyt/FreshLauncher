/*
 * FreshLauncher - Authentication module build file
 * Handles Microsoft OAuth, Offline, and Fresh Account authentication
 */

dependencies {
    implementation(project(":infrastructure:network"))
    implementation(project(":infrastructure:storage"))
    implementation(project(":infrastructure:utils"))
    implementation(project(":infrastructure:logging"))
    implementation("com.auth0:java-jwt:4.4.0")
    implementation("com.auth0:jwks-rsa:0.22.1")
}
