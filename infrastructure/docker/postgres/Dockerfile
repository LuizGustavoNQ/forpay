FROM postgres:17-alpine
COPY init-service-databases.sh /docker-entrypoint-initdb.d/10-init-service-databases.sh
COPY ensure-payment-database.sh /usr/local/bin/ensure-payment-database.sh
RUN sed -i 's/\r$//' /docker-entrypoint-initdb.d/10-init-service-databases.sh /usr/local/bin/ensure-payment-database.sh \
    && chmod +x /docker-entrypoint-initdb.d/10-init-service-databases.sh /usr/local/bin/ensure-payment-database.sh
