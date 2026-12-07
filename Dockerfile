FROM eclipse-temurin:21-jdk
WORKDIR /app
COPY backend/ /app/backend/
COPY frontend/ /app/frontend/
WORKDIR /app/backend
RUN mkdir -p out && javac -d out *.java
ENV KAD_DATA_DIR=/var/data
ENV KAD_FRONTEND_DIR=/app/frontend
EXPOSE 10000
CMD ["java", "-cp", "out", "Main"]
