FROM rust:1-slim AS build
WORKDIR /app
COPY Cargo.toml ./
COPY src ./src
RUN apt-get update && apt-get install -y --no-install-recommends pkg-config && \
    cargo build --release

FROM debian:12-slim
WORKDIR /data
COPY --from=build /app/target/release/shiguang-server /usr/local/bin/shiguang-server
ENV SHIGUANG_DB=/data/shiguang.db
VOLUME ["/data"]
EXPOSE 8787
CMD ["shiguang-server"]
