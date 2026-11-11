package com.dev.lib.storage.domain.adapter;

import com.dev.lib.storage.data.SysFile;
import com.dev.lib.storage.data.SysFileBizIdRepository;
import com.dev.lib.storage.data.SysFileToStorageFileMapper;
import com.dev.lib.storage.domain.model.StorageFile;
import com.dev.lib.storage.domain.model.StorageFileToSysFileMapper;
import com.dev.lib.storage.domain.service.StorageMetadataResolver;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

@Component
@RequiredArgsConstructor
public class StorageFileAdapt implements StorageFileRepo {

    private final SysFileBizIdRepository fileRepository;

    private final SysFileToStorageFileMapper storageFileMapper;

    private final StorageFileToSysFileMapper sysFileMapper;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void remove(String bizId) {

        Optional<SysFile> loadedFile = fileRepository.findByBizId(bizId);
        loadedFile.ifPresent(fileRepository::delete);
    }

    @Override
    public StorageFile findByBizId(String value) {

        return storageFileMapper.convert(fileRepository.findByBizId(value).orElse(null));
    }

    @Override
    public void saveFile(StorageFile storageFile) {

        SysFile sysFile = sysFileMapper.convert(storageFile);
        StorageMetadataResolver.applyDefaults(sysFile);
        fileRepository.save(sysFile);
    }

    @Override
    public List<StorageFile> findByIds(Collection<String> ids) {

        return fileRepository.findAllByBizIdIn(ids)
                .stream()
                .map(storageFileMapper::convert)
                .toList();
    }

    @Override
    public Collection<String> collectRemovePath(Collection<String> ids) {

        List<SysFile> files = fileRepository.findAllByBizIdIn(ids);
        HashSet<String> paths = new HashSet<>();
        for (SysFile file : files) {
            if (file.getStoragePath() != null && !file.getStoragePath().isBlank()) {
                paths.add(file.getStoragePath());
            }
        }

        return paths;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeAllByIds(Collection<String> ids) {

        if (ids == null || ids.isEmpty()) {
            return;
        }
        fileRepository.deleteAllByBizIdIn(ids);
    }

}
