FROM gradle:9.3.0-jdk21 AS builder
WORKDIR /app
COPY build.gradle.kts settings.gradle.kts ./
COPY src ./src
RUN --mount=type=cache,target=/home/gradle/.gradle gradle jsBrowserDistribution --no-daemon --max-workers=2 -Dorg.gradle.jvmargs="-Xmx1024m" -Pkotlin.compiler.execution.strategy=in-process

FROM nginx:1.28-alpine
COPY nginx.conf /etc/nginx/conf.d/default.conf
COPY --from=builder /app/build/dist/js/productionExecutable/ /usr/share/nginx/html/
EXPOSE 8080
