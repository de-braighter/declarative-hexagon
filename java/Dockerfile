# The image that runs a packaged application without hooks, see docs/running.md. Build it from the root of the repository:
#   docker build --file java/Dockerfile --tag hexagon-java .
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /hexagon
COPY schema schema
COPY ui ui
COPY java java
RUN cd java && mvn --batch-mode --quiet -pl start -am -DskipTests package \
      dependency:copy-dependencies -DincludeScope=runtime -DoutputDirectory=target/libraries

FROM eclipse-temurin:21-jre

WORKDIR /hexagon
COPY LICENSE ./
COPY --from=build /hexagon/java/start/target/libraries libraries
COPY --from=build /hexagon/java/start/target/hexagon-start-*.jar libraries/

# An environment that runs an image reaches it from outside and reads its log by a program.
ENV LISTEN=all PORT=8080 HEALTH_PORT=8081 LOG_FORMAT=json
EXPOSE 8080 8081

# A user without rights by its number, so that Kubernetes can see that it is not root.
USER 1000
WORKDIR /application
CMD ["java", "-cp", "/hexagon/libraries/*", "cloud.debraighter.hexagon.start.Run", "/application"]
