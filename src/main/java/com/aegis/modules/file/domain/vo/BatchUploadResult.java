package com.aegis.modules.file.domain.vo;

import com.aegis.modules.file.domain.entity.FileMetadata;
import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import lombok.AllArgsConstructor;
import lombok.Data;

/**
 * 批量上传中单个文件的处理结果，返回顺序与上传顺序一致
 *
 * @author xuesong.lei
 * @since 2026-12-16
 */
@Data
@AllArgsConstructor
@ApiModel("批量文件上传结果VO")
public class BatchUploadResult {

    @ApiModelProperty("原始文件名")
    private String originalFileName;

    @ApiModelProperty("上传成功时的文件元数据")
    private FileMetadata metadata;

    @ApiModelProperty("上传失败时的错误信息")
    private String error;
}
