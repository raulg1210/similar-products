FROM eclipse-temurin:21-jdk AS build
WORKDIR /app
# Dependencies first, so that they are cached while only the code changes.
COPY mvnw pom.xml ./
COPY .mvn .mvn
RUN ./mvnw -B -q dependency:go-offline
COPY src src
RUN ./mvnw -B -q package -DskipTests

FROM eclipse-temurin:21-jre
WORKDIR /app
COPY --from=build /app/target/similar-products-*.jar app.jar
USER nobody
EXPOSE 5000
ENTRYPOINT ["java", "-jar", "app.jar"]
