# SplitLedger API image: build with the Maven wrapper, run on a slim Java 21 runtime.

# ---- Build ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Download dependencies first, so code changes don't re-download them.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN chmod +x mvnw && ./mvnw -B -ntp dependency:go-offline

COPY src src
# Tests run in CI; the image build only packages the app.
RUN ./mvnw -B -ntp -DskipTests package && cp target/*.jar app.jar

# ---- Run ----
FROM eclipse-temurin:21-jre
WORKDIR /app

RUN useradd --system --uid 10001 splitledger
USER splitledger

COPY --from=build /app/app.jar app.jar

# Size the heap from the container's memory limit (free hosting plans have about 512 MB).
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=60 -XX:+UseSerialGC"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
