FROM postgres:17-alpine
COPY init-service-databases.sh /docker-entrypoint-initdb.d/10-init-service-databases.sh
RUN sed -i 's/\r$//' /docker-entrypoint-initdb.d/10-init-service-databases.sh \
    && chmod +x /docker-entrypoint-initdb.d/10-init-service-databases.sh
