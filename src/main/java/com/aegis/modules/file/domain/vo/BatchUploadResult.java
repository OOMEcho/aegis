package com.aegis.modules.file.domain.vo;

import com.aegis.modules.file.domain.entity.FileMetadata;
import lombok.Value;

/** 与请求中的文件按序一一对应，允许同名文件。 */
@Value
public class BatchUploadResult {
    String originalFileName;
    FileMetadata metadata;
    String error;
}
