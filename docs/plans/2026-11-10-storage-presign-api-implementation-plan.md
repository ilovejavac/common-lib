# Storage Presigned API Implementation Plan

## Goal

Move client-side upload/download out of the JVM data path by exposing a uniform presigned-request API from `common-storage`, while keeping `data-manage` as the control plane.

## Confirmed Decisions

- Remove `FileController` from `common-storage`; HTTP endpoints belong to `data-manage`.
- Add `presignUpload`, `presignDownload`, `stat`, and `completeUpload` to `ChainStorageService`.
- Return backend-neutral DTOs: `PresignedUpload`, `PresignedDownload`, and `ObjectStat`.
- Standardize client uploads on `PUT` with a signed `Content-Type` header.
- Add a generic `S3` backend alongside MinIO, RustFS, and OSS.
- `completeUpload` queries storage metadata and persists the real size and content type to `SysFile`.
- Separate `public-endpoint` from the internal backend endpoint so presigned URLs never expose container IPs or storage ports.

## Contract

```json
{
  "fileId": "f_123",
  "upload": {
    "method": "PUT",
    "url": "https://s3.example.com/bucket/key?X-Amz-...",
    "headers": {
      "Content-Type": "image/png"
    },
    "expiresAt": "2026-11-10T11:10:00Z"
  }
}
```

The frontend uses `method`, `url`, and `headers` directly. It does not need a storage SDK.

## Backend Implementations

- MinIO / RustFS / S3: MinIO Java SDK presigned `PUT` and `GET`, `statObject`.
- OSS: native OSS SDK `GeneratePresignedUrlRequest`, `getObjectMetadata`.
- Local: presigned download returns the configured local URL; presigned upload is unsupported.

## Verification

- `mvn -pl common-storage clean test`: 21 unit tests passed; 7 integration tests skipped by default.
- `RUSTFS_IT=true mvn -pl common-storage -Dtest=RustfsChainStorageIntegrationTest test`: 7 tests passed.
- Integration coverage includes presigned upload, presigned download, and `completeUpload`.
