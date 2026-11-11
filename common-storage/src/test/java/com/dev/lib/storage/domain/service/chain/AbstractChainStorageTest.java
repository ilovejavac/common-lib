package com.dev.lib.storage.domain.service.chain;

import com.dev.lib.storage.config.AppStorageProperties;
import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileObjectRepository;
import com.dev.lib.storage.domain.model.ObjectStat;
import com.dev.lib.storage.domain.model.StorageType;
import org.junit.jupiter.api.Test;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class AbstractChainStorageTest {

    @Test
    void saveFileRecordShouldReturnSavedFile() {

        SysFileObjectRepository fileRepository = mock(SysFileObjectRepository.class);
        TestChainStorage storage = new TestChainStorage(
                storageProperties(),
                fileRepository
        );
        when(fileRepository.findByBucketNameAndObjectKeyForUpdate(
                "documents",
                "reports/summary.pdf"
        )).thenReturn(Optional.empty());
        when(fileRepository.save(any(SysFile.class))).thenAnswer(invocation -> {
            SysFile file = invocation.getArgument(0);
            file.setBizId("file-1");
            return file;
        });

        SysFile result = storage.save("documents", "reports/summary.pdf", "/data/summary.pdf", 128L);

        assertThat(result.getBizId()).isEqualTo("file-1");
        assertThat(result.getContentType()).isEqualTo("application/pdf");
        assertThat(result.getCategory()).isEqualTo("document");
    }

    private static AppStorageProperties storageProperties() {

        AppStorageProperties properties = new AppStorageProperties();
        properties.setType(StorageType.LOCAL);
        AppStorageProperties.Local local = new AppStorageProperties.Local();
        local.setPath("/tmp/storage");
        properties.setLocal(local);
        return properties;
    }

    private static final class TestChainStorage extends AbstractChainStorage {

        private TestChainStorage(
                AppStorageProperties fileProperties,
                SysFileObjectRepository fileRepository
        ) {
            super(fileProperties, fileRepository);
        }

        private SysFile save(String bucketName, String objectKey, String storagePath, Long size) {
            return saveFileRecord(bucketName, objectKey, storagePath, size);
        }

        @Override
        public ObjectStat stat(String bucketName, String objectKey) {
            return new ObjectStat(0, null, null);
        }
    }
}
