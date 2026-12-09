FROM python:3.12-alpine
WORKDIR /app
COPY collector.py /app/collector.py
RUN addgroup -S collector && adduser -S -G collector collector && mkdir -p /data && chown collector:collector /data
USER collector
ENV GEMINI_COLLECTOR_HOST=0.0.0.0 GEMINI_COLLECTOR_PORT=4318 GEMINI_COLLECTOR_DB=/data/queue.sqlite3
EXPOSE 4318
CMD ["python", "/app/collector.py"]
