val kotlinxCoroutinesVersion: String = project.property("kotlinxCoroutinesVersion").toString()
val kotlinxSerializationVersion: String = project.property("kotlinxSerializationVersion").toString()
val ktorVersion: String = project.property("ktorVersion").toString()
val logbackVersion: String = project.property("logbackVersion").toString()
val jacksonVersion: String = project.property("jacksonVersion").toString()
val jsoupVersion: String = project.property("jsoupVersion").toString()
val guavaVersion: String = project.property("guavaVersion").toString()
val playwrightVersion: String = project.property("playwrightVersion").toString()
val jetbrainsAnnotationsVersion: String = project.property("jetbrainsAnnotationsVersion").toString()
val kotlinVersion: String = "2.5.0"

plugins {
    kotlin("jvm") version "2.5.0"
    id("io.github.ben-manes.versions") version "0.67.0"
    id("com.vanniktech.maven.publish") version "0.37.0"
    id("signing")
}

group = "com.blr19c.falowp"
version = "3.0.0-alpha.4.1"

kotlin {
    jvmToolchain(25)
}

repositories {
    mavenCentral()
}

dependencies {
    implementation(kotlin("reflect"))

    //kotlinx-coroutines
    api("org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:$kotlinxCoroutinesVersion")

    //kotlinx-serialization
    api(platform("org.jetbrains.kotlinx:kotlinx-serialization-bom:$kotlinxSerializationVersion"))

    // Ktor server
    api("io.ktor:ktor-server-core-jvm:$ktorVersion")
    api("io.ktor:ktor-server-cio-jvm:${ktorVersion}")
    api("io.ktor:ktor-server-websockets-jvm:${ktorVersion}")
    api("io.ktor:ktor-server-content-negotiation-jvm:$ktorVersion")
    api("io.ktor:ktor-server-auth-jvm:$ktorVersion")
    api("io.ktor:ktor-server-config-yaml-jvm:$ktorVersion")

    // Ktor client
    api("io.ktor:ktor-client-core-jvm:$ktorVersion")
    api("io.ktor:ktor-client-cio-jvm:${ktorVersion}")
    api("io.ktor:ktor-client-websockets-jvm:${ktorVersion}")
    api("io.ktor:ktor-client-encoding-jvm:$ktorVersion")
    api("io.ktor:ktor-client-content-negotiation-jvm:$ktorVersion")
    api("io.ktor:ktor-client-logging-jvm:$ktorVersion")

    //logback
    api("ch.qos.logback:logback-classic:$logbackVersion")
    //jackson
    api("tools.jackson.module:jackson-module-kotlin:$jacksonVersion")
    //yaml
    api("tools.jackson.dataformat:jackson-dataformat-yaml:${jacksonVersion}")
    //guava
    api("com.google.guava:guava:$guavaVersion")
    //html处理
    api("org.jsoup:jsoup:$jsoupVersion")
    //浏览器
    api("com.microsoft.playwright:playwright:$playwrightVersion")
}

configurations.all {
    resolutionStrategy {
        force("org.jetbrains.kotlinx:kotlinx-coroutines-core:$kotlinxCoroutinesVersion")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-jdk8:$kotlinxCoroutinesVersion")
        force("org.jetbrains.kotlinx:kotlinx-coroutines-slf4j:$kotlinxCoroutinesVersion")
        force("org.jetbrains:annotations:$jetbrainsAnnotationsVersion")
        force("com.google.guava:guava:$guavaVersion")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk7:$kotlinVersion")
        force("org.jetbrains.kotlin:kotlin-stdlib-jdk8:$kotlinVersion")
    }
}

val javadocJar = tasks.register<Jar>("javadocJar") {
    description = "javadoc"
    archiveClassifier.set("javadoc")
    from(tasks.getByName("javadoc"))
}

val sourcesJar = tasks.register<Jar>("sourcesJar") {
    description = "sources"
    archiveClassifier.set("sources")
    from(sourceSets.main.get().allSource)
}

tasks.named("assemble") {
    dependsOn(javadocJar, sourcesJar)
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()
    coordinates(
        groupId = project.group.toString(),
        artifactId = "falowp-bot-system",
        version = project.version.toString()
    )
    pom {
        name.set("${project.group}:falowp-bot-system")
        description.set("FalowpBot system infrastructure")
        url.set("https://github.com/falowp-bot")

        scm {
            url.set("https://github.com/falowp-bot/falowp-bot-system")
            connection.set("scm:git:https://github.com/falowp-bot/falowp-bot-system.git")
            developerConnection.set("scm:git:ssh://git@github.com/falowp-bot/falowp-bot-system.git")
        }

        licenses {
            license {
                name.set("Apache-2.0 license")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }

        developers {
            developer {
                id.set("falowp")
                name.set("falowp")
                organization.set("falowp")
                organizationUrl.set("https://falowp.blr19c.com")
                timezone.set("+8")
                roles.set(listOf("owner"))
            }
        }
    }
}

signing {
    val key = findProperty("signingInMemoryKey") as String?
    val pass = findProperty("signingInMemoryKeyPassword") as String?
    if (!key.isNullOrBlank() && !pass.isNullOrBlank()) {
        useInMemoryPgpKeys(key, pass)
    } else {
        //如果本地gpg采用homebrew安装 需要手动指定位置
        //signing.gnupg.executable=/opt/homebrew/bin/gpg
        //如果本地gpg出现无法输入密码问题 请尝试
        //brew install pinentry-mac
        //echo "pinentry-program /opt/homebrew/bin/pinentry-mac" >> ~/.gnupg/gpg-agent.conf
        //gpgconf --kill gpg-agent
        useGpgCmd()
    }
    sign(publishing.publications)
}
