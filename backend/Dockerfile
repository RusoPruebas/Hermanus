# Imagen del backend en dos etapas:
#   1. "compilacion": JDK completo + Gradle para generar el .jar.
#   2. Imagen final: solo el JRE y el .jar (más pequeña y con menos superficie de ataque).

FROM eclipse-temurin:25-jdk AS compilacion
WORKDIR /fuente

# Primero solo lo necesario para descargar dependencias: si no cambia build.gradle,
# Docker reutiliza esta capa y las siguientes compilaciones son mucho más rápidas.
COPY gradlew *.gradle ./
COPY gradle gradle
# Por si gradlew llegó con saltos de línea de Windows (CRLF): en Linux no se ejecutaría.
RUN sed -i 's/\r$//' gradlew && chmod +x gradlew && ./gradlew --no-daemon dependencies > /dev/null

COPY src src
# Los tests NO se ejecutan aquí: ya los ejecuta la CI con PostgreSQL real (Testcontainers).
RUN ./gradlew --no-daemon bootJar -x test \
    && cp "$(ls build/libs/*.jar | grep -v plain)" /fuente/app.jar


FROM eclipse-temurin:25-jre

# Nunca como root: si alguien explotara un fallo, no tendría permisos sobre el contenedor.
RUN groupadd --system hermanus && useradd --system --gid hermanus --no-create-home hermanus
WORKDIR /app
COPY --from=compilacion /fuente/app.jar app.jar
RUN mkdir -p /app/datos-ficheros && chown hermanus:hermanus /app/datos-ficheros
USER hermanus

ENV HERMANUS_ALMACENAMIENTO_DIR=/app/datos-ficheros
EXPOSE 8080
# MaxRAMPercentage: Java respeta el límite de memoria del contenedor (importante en planes gratuitos).
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
