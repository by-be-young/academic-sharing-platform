FROM eclipse-temurin:25-jre
WORKDIR /app
COPY scholar-service/target/scholar-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_SCHOLAR_BIND=0.0.0.0
EXPOSE 8082
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
