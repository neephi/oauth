plugins {
    `java-library`
    id("com.vanniktech.maven.publish")
}

mavenPublishing {
    publishToMavenCentral()
    signAllPublications()
    coordinates(group.toString(), project.name, version.toString())
    pom {
        name.set("IAM Risk SDK - ${project.name}")
        description.set("Spring AMQP listener adapter for IAM step-up enforcement.")
        url.set("https://github.com/neephi/oauth")
        licenses {
            license {
                name.set("Apache License, Version 2.0")
                url.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
                distribution.set("https://www.apache.org/licenses/LICENSE-2.0.txt")
            }
        }
        developers {
            developer {
                id.set("neephi")
                name.set("neephi")
                url.set("https://github.com/neephi")
            }
        }
        scm {
            url.set("https://github.com/neephi/oauth")
            connection.set("scm:git:https://github.com/neephi/oauth.git")
            developerConnection.set("scm:git:ssh://git@github.com/neephi/oauth.git")
        }
    }
}

dependencies {
    api(platform("org.springframework.boot:spring-boot-dependencies:4.2.1"))
    api(project(":iam-risk-spring-boot-starter"))
    api("org.springframework.amqp:spring-rabbit")
    testImplementation("org.mockito:mockito-core")
    testImplementation("org.testcontainers:testcontainers-junit-jupiter:2.0.5")
    testImplementation("org.testcontainers:testcontainers-rabbitmq:2.0.5")
}