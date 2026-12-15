FROM eclipse-temurin:25-jre
WORKDIR /app
COPY admin-service/target/admin-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_ADMIN_BIND=0.0.0.0
EXPOSE 8085
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
