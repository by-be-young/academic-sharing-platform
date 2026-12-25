FROM eclipse-temurin:25-jre
WORKDIR /app
RUN mkdir -p /app/data && chown 10001:10001 /app/data
COPY stats-service/target/stats-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_STATS_BIND=0.0.0.0
EXPOSE 8086
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
