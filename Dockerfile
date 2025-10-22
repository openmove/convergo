FROM maven:3-eclipse-temurin-17 AS builder

WORKDIR /
COPY ./ /app

WORKDIR /app
RUN mvn package

FROM eclipse-temurin:17
WORKDIR /home

COPY --from=builder /app/target/convergo.jar /home

CMD ["java","-Xmx8g","-jar","/home/convergo.jar"]
