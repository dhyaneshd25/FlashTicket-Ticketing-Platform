# ---- Stage 1: Build and unpack standard WAR for standalone Tomcat ----
FROM maven:3.9.9-eclipse-temurin-17 AS build
WORKDIR /app

# Cache Maven dependencies before copying source code
COPY pom.xml .
RUN mvn -B -ntp dependency:go-offline

COPY src ./src
RUN mvn -B -ntp clean package -DskipTests \
    && mkdir -p /app/webapp \
    && cd /app/webapp \
    && jar -xf /app/target/flashticket.war.original \
    && rm -f \
       /app/webapp/WEB-INF/lib/jakarta.servlet-api-*.jar \
       /app/webapp/WEB-INF/lib/jakarta.el-api-*.jar \
       /app/webapp/WEB-INF/lib/tomcat-embed-el-*.jar

# ---- Stage 2: Unpacked standalone Tomcat 10.1 (avoids executable-WAR JSP hangs) ----
FROM tomcat:10.1-jre17

RUN rm -rf /usr/local/tomcat/webapps/*
COPY --from=build /app/webapp /usr/local/tomcat/webapps/ROOT

# Skip TLD scanning on non-JSTL JARs (keeps Spring's ServletContainerInitializer intact)
RUN sed -i 's|</Context>|    <JarScanner><JarScanFilter defaultTldScan="false" tldSkip="*" tldScan="jakarta.servlet.jsp.jstl*.jar" defaultPluggabilityScan="true"/></JarScanner>\n</Context>|' \
    /usr/local/tomcat/conf/context.xml

# Disable Jasper JSP development mode in production (only add if not already configured)
RUN if ! grep -q '<param-name>development</param-name>' /usr/local/tomcat/conf/web.xml; then \
        sed -i 's|<servlet-class>org.apache.jasper.servlet.JspServlet</servlet-class>|<servlet-class>org.apache.jasper.servlet.JspServlet</servlet-class>\n        <init-param><param-name>development</param-name><param-value>false</param-value></init-param>|' \
        /usr/local/tomcat/conf/web.xml; \
    fi

# Run as non-root user with writable conf/logs/temp/work/webapps
RUN groupadd --system appuser && useradd --system --gid appuser appuser \
    && chown -R appuser:appuser /usr/local/tomcat/conf /usr/local/tomcat/logs /usr/local/tomcat/temp /usr/local/tomcat/work /usr/local/tomcat/webapps
USER appuser

# Render injects PORT at runtime; default to 8080 locally
ENV PORT=8080 \
    FLASHTICKET_REDIS_KAFKA_ENABLED=false \
    CATALINA_OPTS="-XX:+UseContainerSupport -XX:MaxRAMPercentage=65.0 -XX:+UseSerialGC -Djava.security.egd=file:/dev/./urandom"

EXPOSE 8080

# Bind Tomcat HTTP connector to Render's PORT, then exec so Tomcat receives SIGTERM directly
ENTRYPOINT ["sh", "-c", "sed -i -E \"s/Connector port=\\\"[0-9]+\\\"/Connector port=\\\"${PORT}\\\"/\" /usr/local/tomcat/conf/server.xml && exec catalina.sh run"]
