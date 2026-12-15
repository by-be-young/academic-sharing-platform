FROM eclipse-temurin:25-jre
WORKDIR /app
COPY gateway/target/gateway-0.1.0-SNAPSHOT.jar /app/service.jar
ENV ASP_GATEWAY_BIND=0.0.0.0
EXPOSE 8080
USER 10001:10001
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
