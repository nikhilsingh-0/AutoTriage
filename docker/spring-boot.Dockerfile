FROM eclipse-temurin:21-jre

ARG JAR_FILE
WORKDIR /app
COPY ${JAR_FILE} app.jar
ENV JAVA_TOOL_OPTIONS="-Xms48m -Xmx160m -XX:+UseSerialGC -Dfile.encoding=UTF-8"
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
