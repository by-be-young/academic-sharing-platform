FROM eclipse-temurin:25-jre
WORKDIR /app
COPY search-service/target/search-service-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_SEARCH_BIND=0.0.0.0
EXPOSE 8083
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
