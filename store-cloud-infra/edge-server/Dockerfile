#### Start of builder image
# ------------------------
# Builder stage to prepare application for final image
FROM eclipse-temurin:25-jre-jammy as builder
WORKDIR temp

# Fatjar location, but could be set to different location from command line
ARG JAR_FILE=target/*.jar

# Copy fat jar file to current image builder
COPY ${JAR_FILE} application.jar

# Extract the jar file layers
RUN java -Djarmode=tools -jar application.jar extract --launcher \
    --layers dependencies,spring-boot-loader,snapshot-dependencies,application --destination layers

#### End of builder stage

#### Start of actual image
# ------------------------
# Build image based on latest JDK 17 base image
FROM eclipse-temurin:25-jre-jammy

# Set image information, but could be set to different location from command line
ARG IMAGE_VERSION="1.0-SNAPSHOT"
ARG IMAGE_NAME="Edge Server"
ARG MAINTAINER="Mohamed Taman <mohamed.taman@gmail.com>"

LABEL version=${IMAGE_VERSION} name=${IMAGE_NAME} maintainer=${MAINTAINER}

# Limiting security access to not user root user
RUN addgroup siriusxi && useradd -g siriusxi -ms /bin/bash taman

# Setting user to current created user
USER taman

# Set working directory to application folder
WORKDIR /home/taman/application

# Copy all layers from builder stage to current image
COPY --from=builder /temp/layers/dependencies/ ./
COPY --from=builder /temp/layers/snapshot-dependencies/ ./
COPY --from=builder /temp/layers/spring-boot-loader/ ./
COPY --from=builder /temp/layers/application/ ./

# Expose current server to port 8443 secure port
EXPOSE 8443

ARG JAVA_OPTS=""

# Run the application with JVM configs if any
ENTRYPOINT ["bash", "-c", \
"java -server -XX:+UseContainerSupport -XX:+ShowCodeDetailsInExceptionMessages \
-XX:+AlwaysActAsServerClassMachine -XX:+UseG1GC -XX:+UseStringDeduplication ${JAVA_OPTS} \
org.springframework.boot.loader.launch.JarLauncher ${0} ${@}"]