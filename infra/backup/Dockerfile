# Резервное копирование (DEPLOYMENT_ARCHITECTURE §6, NFR-070–NFR-072): тот же PostgreSQL 16.16, что и у базы,
# чтобы pg_dump и pg_restore совпадали по версии с сервером; age шифрует копию, rclone выгружает её вне сервера.
FROM postgres:16.16

RUN apt-get update \
    && apt-get install -y --no-install-recommends age rclone ca-certificates \
    && rm -rf /var/lib/apt/lists/*

COPY backup.sh restore.sh entrypoint.sh /usr/local/bin/
RUN chmod 0755 /usr/local/bin/backup.sh /usr/local/bin/restore.sh /usr/local/bin/entrypoint.sh \
    && mkdir -p /backups && chown postgres:postgres /backups

# Копии делаются не под root; базу контейнер не запускает
USER postgres
ENV TZ=Asia/Bishkek
VOLUME ["/backups"]
ENTRYPOINT ["/usr/local/bin/entrypoint.sh"]
