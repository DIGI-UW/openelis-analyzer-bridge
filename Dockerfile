##
# Build Stage
#
# The jar is the same on every platform, so it is built once, natively, and only the run stage
# is built per target platform.
#
# Maven's downloads go into the image layers. A layer comes back from a build cache on a machine
# that has never built this image. A cache mount does not, and a step that reruns there
# downloads everything again.
FROM --platform=$BUILDPLATFORM maven:3.9.16-eclipse-temurin-21 AS build

##
# Dependencies
#
# Both builds run once with only their poms, so every dependency and plugin lands in a layer
# that changes only when a pom does. The library is installed empty so that the Bridge's pom
# resolves. The Bridge jar is not repackaged here: without source it has no main class.
#
ADD ./astm-http-lib/pom.xml /build/astm-http-lib/pom.xml
ADD ./pom.xml /build/pom.xml
RUN mvn -B -f /build/astm-http-lib/pom.xml clean install -DskipTests \
  && mvn -B -f /build/pom.xml clean package -DskipTests -Dspring-boot.repackage.skip=true

##
# Build Project
#
ADD ./astm-http-lib/src /build/astm-http-lib/src
ADD ./contracts /build/contracts
ADD ./templates /build/templates
ADD ./src /build/src
RUN mvn -B -f /build/astm-http-lib/pom.xml clean install -DskipTests \
  && mvn -B -f /build/pom.xml clean package -DskipTests

##
# Run Stage
#
FROM eclipse-temurin:21-jre-alpine

RUN apk add --no-cache curl gcompat

RUN addgroup -S astm --gid 9257 && adduser -S astm -s /bin/bash -u 9257 -G astm
RUN mkdir /app
RUN chown astm:astm /app

RUN mkdir -p /data/bridge-public /data/openelis-analyzer-bridge && chown -R astm:astm /data
VOLUME /data/openelis-analyzer-bridge
# The outbox and FILE state default to the JVM temporary directory, which does not survive the
# container being recreated. The outbox is the only copy of a result OpenELIS has not accepted.
ENV BRIDGE_OUTBOX_DB_PATH=/data/openelis-analyzer-bridge/outbox.db \
    BRIDGE_FILE_STATE_STORE_PATH=/data/openelis-analyzer-bridge/state.db


#Deploy the jar into java image
COPY --from=build /build/target/*.jar /app/openelis-analyzer-bridge.jar

ADD healthcheck.sh /app/healthcheck.sh
ADD docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chown astm:astm /app/docker-entrypoint.sh; \
  chmod 770 /app/docker-entrypoint.sh;  \
  chown astm:astm /app/openelis-analyzer-bridge.jar; \
  chmod 770 /app/openelis-analyzer-bridge.jar; \
  chown astm:astm /app/healthcheck.sh; \
  chmod 770 /app/healthcheck.sh;

USER astm:astm

ENTRYPOINT [ "/app/docker-entrypoint.sh" ]
