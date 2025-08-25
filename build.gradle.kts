import org.springframework.boot.gradle.tasks.bundling.BootJar

plugins {
    id("java-library")
    id("org.springframework.boot") version "2.7.18"
    id("io.spring.dependency-management") version "1.0.15.RELEASE"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
    sourceCompatibility = JavaVersion.VERSION_11
}

configurations.all {
    exclude(group = "org.slf4j", module = "slf4j-reload4j")
}

repositories {
    mavenCentral()
}

dependencies {
    // Spring
    api("org.springframework.boot:spring-boot-starter-actuator")
    api("org.springframework.boot:spring-boot-starter-aop")
    api("org.springframework.boot:spring-boot-starter-web")
    api("org.springframework.boot:spring-boot-starter-security")
    api("org.springframework.boot:spring-boot-starter-jdbc")
    api("org.springframework.boot:spring-boot-starter-data-jpa")
    api("org.springframework.cloud:spring-cloud-starter-openfeign")
    annotationProcessor("org.springframework.boot:spring-boot-configuration-processor")

    //jsonb type handling postgresql
    api("io.hypersistence:hypersistence-utils-hibernate-55:3.9.2")
    // QueryDSL
    // 취약점 https://www.mend.io/vulnerability-database/CVE-2024-49203?utm_source=JetBrains
    // TODO: 버전 변경 필요
    api("com.querydsl:querydsl-jpa:5.0.0")
    annotationProcessor("com.querydsl:querydsl-apt:5.0.0:jpa")
    annotationProcessor("jakarta.persistence:jakarta.persistence-api")
    annotationProcessor("jakarta.annotation:jakarta.annotation-api")
    implementation("com.github.albfernandez:juniversalchardet:2.4.0")

    // 외부 Http 클라이언트 설정 라이브러리
    implementation("org.apache.httpcomponents:httpclient:4.5.13")
    // JWT
    implementation("io.jsonwebtoken:jjwt-api:0.11.5")
    runtimeOnly("io.jsonwebtoken:jjwt-impl:0.11.5")
    implementation("io.jsonwebtoken:jjwt-jackson:0.11.5")
    // DB
    implementation("org.postgresql:postgresql:42.7.2")
    // Minio
    implementation("io.minio:minio:8.5.14")
    // 다양한 압축 및 아카이브 형식을 처리할 수 있는 라이브러리
    api("org.apache.commons:commons-compress:1.27.1")
    // MS Office 파일 포맷(HSSF, XSSF 등)을 처리하기 위한 라이브러리
    api("org.apache.poi:poi:5.3.0")
    // Office Open XML 포맷을 처리하기 위한 추가 모듈.
    api("org.apache.poi:poi-ooxml:5.3.0")
    // Mozilla Charset Detector (문자 인코딩 감지를 위한 경량 Java 구현)
    implementation("com.github.albfernandez:juniversalchardet:2.4.0")
    // CSV
    api("org.apache.commons:commons-csv:1.12.0")
    // Parquet
    implementation("org.apache.parquet:parquet-hadoop:1.13.1")
    implementation("org.apache.parquet:parquet-column:1.13.1")
    implementation("org.apache.parquet:parquet-common:1.13.1")
    implementation("org.apache.parquet:parquet-encoding:1.13.1")
    implementation("org.apache.parquet:parquet-avro:1.13.1")
    implementation("org.apache.avro:avro:1.11.3")
    implementation("org.apache.hadoop:hadoop-common:3.3.6")
    // 마이바티스
    implementation("org.mybatis.spring.boot:mybatis-spring-boot-starter:2.3.2")
    // 스웨거
    api("org.springdoc:springdoc-openapi-ui:1.6.11")
    // Jackson & XML
    api("com.fasterxml.jackson.dataformat:jackson-dataformat-xml:2.15.0")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.15.0")
    
    // OpenSearch
    implementation("org.opensearch.client:opensearch-java:3.1.0")
    implementation("org.apache.httpcomponents.client5:httpclient5:5.2.1")
    
    // Lombok
    compileOnly("org.projectlombok:lombok:1.18.30")
    annotationProcessor("org.projectlombok:lombok:1.18.30")
}

dependencyManagement {
    imports {
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:2021.0.8")
    }
}

// Querydsl 빌드 옵션 (옵셔널)
val generated = "src/main/generated"

// querydsl QClass 파일 생성 위치를 지정
tasks.withType<JavaCompile>().configureEach {
    options.generatedSourceOutputDirectory.set(file(generated))
}

// java source set 에 querydsl QClass 위치 추가
sourceSets {
    named("main") {
        java.srcDir(generated)
    }
}

// gradle clean 시에 QClass 디렉토리 삭제
tasks.named<Delete>("clean") {
    delete(file(generated))
}

// bootJar 태스크 비활성화, jar 태스크 활성화
tasks.named<BootJar>("bootJar") {
    enabled = false
}
tasks.named<Jar>("jar") {
    enabled = true
}

// 메인 클래스 지정
springBoot {
    mainClass.set("com.example.krihs.DataMigrationApplication")
} 