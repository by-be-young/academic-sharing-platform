FROM eclipse-temurin:25.0.3_9-jre@sha256:7c1c6297dc3a3ff947922f3ab14ecd326e29083b9edaa8dbff3b94fef1688311
ARG MODULE
WORKDIR /app
COPY ${MODULE}.jar app.jar
RUN mkdir /app/data && chown 10001:10001 /app/data
USER 10001:10001
ENV ASP_SERVER_ADDRESS=0.0.0.0
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
