FROM eclipse-temurin:25-jre
WORKDIR /app
COPY target/gateway-0.1.0-SNAPSHOT.jar app.jar
USER 10001:10001
ENV ASP_SERVER_ADDRESS=0.0.0.0
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
