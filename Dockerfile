# ---- Build stage: compile and package the jar ----
FROM eclipse-temurin:21-jdk AS build
WORKDIR /app

# Copy the wrapper and pom first so dependencies are cached between builds
COPY .mvn .mvn
COPY mvnw pom.xml ./
RUN chmod +x mvnw && ./mvnw -q dependency:go-offline

COPY src src
RUN ./mvnw -q package -DskipTests

# ---- Run stage: only the JRE and the jar ----
FROM eclipse-temurin:21-jre
WORKDIR /app

# Don't run as root inside the container
RUN useradd --system --uid 1001 finledger
COPY --from=build /app/target/*.jar app.jar
USER finledger

EXPOSE 8080

# Cap the heap at 75% of the container's memory (free tiers have ~512 MB);
# SerialGC uses the least memory, which suits a single small instance
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+UseSerialGC", "-jar", "app.jar"]