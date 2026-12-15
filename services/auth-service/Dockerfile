FROM eclipse-temurin:25-jre
WORKDIR /app
COPY auth-service/target/auth-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_AUTH_BIND=0.0.0.0
EXPOSE 8081
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
