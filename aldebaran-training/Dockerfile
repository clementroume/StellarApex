# ==============================================================================
# STAGE 1: Builder (Maven Build)
# ==============================================================================
# Use a standard JDK image to compile the application.
FROM eclipse-temurin:25-jdk AS builder

WORKDIR /app

# The build context is the repository root (root Maven reactor, D274): copy the wrapper, the root
# pom and every module pom (the reactor needs them all to resolve), then only the sources this
# service is built from.
COPY mvnw .
COPY .mvn .mvn
COPY pom.xml .
COPY sol-commons/pom.xml sol-commons/
COPY antares-auth/pom.xml antares-auth/
COPY aldebaran-training/pom.xml aldebaran-training/
COPY rigel-planning/pom.xml rigel-planning/
COPY bellatrix-swagger/pom.xml bellatrix-swagger/
COPY sol-commons/src sol-commons/src
COPY aldebaran-training/src aldebaran-training/src

# Build the executable JAR of this service and of the modules it depends on, skipping tests.
# The local Maven repository is a BuildKit cache, so dependencies are not downloaded on each build.
RUN --mount=type=cache,target=/root/.m2 chmod +x mvnw && ./mvnw -B -q -pl aldebaran-training -am clean package -DskipTests

# ==============================================================================
# STAGE 2: Optimizer (Layer Extraction)
# ==============================================================================
# Use a JRE image to extract the Spring Boot layers.
# This allows us to copy dependencies and application code separately in the final stage,
# optimizing storage and caching.
FROM eclipse-temurin:25-jre AS optimizer

WORKDIR /app

# Retrieve the JAR built in the previous stage.
COPY --from=builder /app/aldebaran-training/target/*.jar app.jar

# Extract the layers (dependencies, spring-boot-loader, etc.) into the 'extracted' directory.
RUN java -Djarmode=tools -jar app.jar extract --layers --launcher --destination extracted

# ==============================================================================
# STAGE 3: Runtime (Distroless Base)
# ==============================================================================
# Use the Google Distroless image for Java 25.
# This image is minimal (no shell, no package manager) and runs as non-root for enhanced security.
FROM gcr.io/distroless/java25-debian13:nonroot

WORKDIR /app

# Copy the extracted layers from the optimizer stage.
# The order matters: 'dependencies' change least often, so they are copied first.
# 'application' changes most often, so it is copied last to invalidate fewer cache layers.
COPY --from=optimizer /app/extracted/dependencies/ ./
COPY --from=optimizer /app/extracted/spring-boot-loader/ ./
COPY --from=optimizer /app/extracted/snapshot-dependencies/ ./
COPY --from=optimizer /app/extracted/application/ ./

# Expose application ports
EXPOSE 8081

# Start the application using the Spring Boot JarLauncher.
# It automatically reconstructs the classpath from the layers.
ENTRYPOINT ["java", "org.springframework.boot.loader.launch.JarLauncher"]