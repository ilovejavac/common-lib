# Storage

The storage context owns file storage addressed by bucket and object key, independent of the backend that serves it.

## Language

**Storage Backend**:
The object-storage system serving an application's file operations, such as Local, OSS, MinIO, or RustFS.
_Avoid_: storage provider, storage type

**Bucket**:
A named container that groups objects.
_Avoid_: directory, folder

**Object Key**:
The identifier of an object within a bucket.
_Avoid_: path, filename, virtual path

**RustFS**:
An S3-compatible object-storage server supported as a storage backend.
_Avoid_: RustFS provider, S3 provider

**Presigned Request**:
A time-limited request signed for one storage operation, allowing a client to upload or download without storage credentials.
_Avoid_: temporary URL, signed link
