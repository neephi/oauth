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
        description.set("gRPC server interception for step-up enforcement in the IAM Risk SDK.")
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
    api("io.grpc:grpc-api:1.75.0")
    testImplementation(platform("org.springframework.boot:spring-boot-dependencies:4.2.1"))
    testImplementation("org.mockito:mockito-core")
}