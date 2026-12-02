FROM eclipse-temurin:25-jre
WORKDIR /app
COPY output-service/target/output-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_OUTPUT_BIND=0.0.0.0
EXPOSE 8084
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
