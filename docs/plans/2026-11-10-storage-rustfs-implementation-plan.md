# Storage RustFS Implementation Plan

## Goal

Add a RustFS adapter to `common-storage` so `app.storage.type=rustfs` or a single fully configured RustFS backend selects a working storage implementation.

## Confirmed Decisions

- Reuse the existing MinIO Java SDK because RustFS is S3-compatible and the SDK is already managed and optional.
- Extract shared S3 operations into `AbstractS3ChainStorage`; MinIO and RustFS subclasses only construct their clients.
- Add optional `app.storage.rustfs.region` with a default of `cn-shanghai`.
- Keep `bucket` required for backend selection, matching the existing MinIO and OSS contract.
- Match MinIO adapter behavior, including bucket auto-creation and compose-based large-object append.
- Do not add a RustFS service to `docker/docker-compose.yaml`.

## Runtime Design

```text
Storage.bucket(...).object(...)
        |
        v
ChainStorageService
        |
        +-- AbstractS3ChainStorage
        |       +-- MinioChainStorage
        |       +-- RustfsChainStorage
        |
        +-- LocalChainStorage
        +-- OssChainStorage
```

`RustfsChainStorage` registers only when `StorageType.RUSTFS` is the resolved backend and `io.minio.MinioClient` is present.

## Test Strategy

- Unit tests cover backend auto-selection and the existing MinIO behavior.
- `RustfsChainStorageIntegrationTest` is skipped by default and runs only when `RUSTFS_IT=true`.
- The integration test covers bucket auto-creation, upload/download, write, append (including multipart-copy size), copy, replaceLines, presigned HTTP GET, and delete against a real RustFS instance.

## Server Verification

- RustFS `1.0.4` runs on `10.10.24.244` with a persistent named volume.
- Test credentials live outside the repository.
- Server and client both use `RUSTFS_REGION=cn-shanghai`.
- Integration tests connect directly to `http://10.10.24.244:9000`.

## Verification Evidence

- `mvn -pl common-storage test`: 17 unit tests passed; 6 integration tests skipped by default.
- `RUSTFS_IT=true mvn -pl common-storage -Dtest=RustfsChainStorageIntegrationTest test`: 6 tests passed.
- The integration suite passed twice, confirming bucket cleanup and repeatability.
- RustFS container: `rustfs/rustfs:1.0.4`, restart policy `unless-stopped`, named volume `rustfs-data`.
