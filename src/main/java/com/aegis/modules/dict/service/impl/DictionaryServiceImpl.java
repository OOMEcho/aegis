package com.aegis.modules.dict.service.impl;

import com.aegis.common.constant.CommonConstants;
import com.aegis.common.domain.vo.PageVO;
import com.aegis.common.exception.BusinessException;
import com.aegis.modules.dict.domain.dto.DictionaryDTO;
import com.aegis.modules.dict.domain.entity.Dictionary;
import com.aegis.modules.dict.domain.vo.DictionaryVO;
import com.aegis.modules.dict.mapper.DictionaryMapper;
import com.aegis.modules.dict.service.DictionaryConvert;
import com.aegis.modules.dict.service.DictionaryService;
import com.aegis.utils.PageUtils;
import com.aegis.utils.SecurityUtils;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.ObjectUtils;
import com.baomidou.mybatisplus.core.toolkit.StringUtils;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

/**
 * 字典业务实现层
 *
 * @author xuesong.lei
 * @since 2025-09-08
 */
@Service
@RequiredArgsConstructor
public class DictionaryServiceImpl implements DictionaryService {

    private final DictionaryMapper dictionaryMapper;

    private final DictionaryConvert dictionaryConvert;

    @Override
    public PageVO<DictionaryVO> pageList(DictionaryDTO dto) {
        LambdaQueryWrapper<Dictionary> queryWrapper = new LambdaQueryWrapper<>();

        queryWrapper.like(StringUtils.isNotBlank(dto.getDictName()), Dictionary::getDictName, dto.getDictName())
                .like(StringUtils.isNotBlank(dto.getDictType()), Dictionary::getDictType, dto.getDictType())
                .like(StringUtils.isNotBlank(dto.getDictLabel()), Dictionary::getDictLabel, dto.getDictLabel())
                .eq(StringUtils.isNotBlank(dto.getStatus()), Dictionary::getStatus, dto.getStatus());

        return PageUtils.of(dto).pagingAndConvert(dictionaryMapper, queryWrapper, dictionaryConvert::toDictionaryVo);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String add(DictionaryDTO dto) {
        if (isContainUpperCase(dto.getDictType())) {
            throw new BusinessException("字典类型必须为大写");
        }

        Dictionary dictionary = dictionaryConvert.toDictionary(dto);

        // 同一类型内的字典值唯一，包含停用项
        checkSameDictionary(dictionary);

        dictionary.setCreateBy(SecurityUtils.getUserId());
        dictionaryMapper.insert(dictionary);

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String update(DictionaryDTO dto) {
        if (isContainUpperCase(dto.getDictType())) {
            throw new BusinessException("字典类型必须为大写");
        }

        Dictionary existing = dictionaryMapper.selectById(dto.getId());
        if (existing == null) {
            throw new BusinessException("字典项不存在");
        }
        if (!existing.getDictType().equals(dto.getDictType()) || !existing.getDictValue().equals(dto.getDictValue())) {
            throw new BusinessException("字典类型和键值创建后不可修改，请停用旧项后新增");
        }

        Dictionary dictionary = dictionaryConvert.toDictionary(dto);

        // 同一类型内的字典值唯一，包含停用项
        checkSameDictionary(dictionary);

        dictionary.setUpdateBy(SecurityUtils.getUserId());
        if (dictionaryMapper.updateById(dictionary) != 1) {
            throw new BusinessException("数据已更新或删除，请刷新后重试");
        }

        return CommonConstants.SUCCESS_MESSAGE;
    }

    @Override
    public List<DictionaryVO> list(String dictType) {
        LambdaQueryWrapper<Dictionary> queryWrapper = new LambdaQueryWrapper<>();

        queryWrapper.eq(Dictionary::getDictType, dictType);

        return dictionaryMapper.selectList(queryWrapper).stream()
                .map(dictionaryConvert::toDictionaryVo)
                .collect(Collectors.toList());
    }

    private void checkSameDictionary(Dictionary dictionary) {
        LambdaQueryWrapper<Dictionary> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(Dictionary::getDictType, dictionary.getDictType())
                .ne(ObjectUtils.isNotEmpty(dictionary.getId()), Dictionary::getId, dictionary.getId());

        List<Dictionary> result = dictionaryMapper.selectList(queryWrapper);

        if (result != null && !result.isEmpty()) {
            result.forEach(item -> {
                if (!item.getDictName().equals(dictionary.getDictName()) || !item.getDictType().equals(dictionary.getDictType())) {
                    throw new BusinessException("字典名称或字典类型与现存的字典数据不匹配");
                }
                if (item.getDictValue().equals(dictionary.getDictValue())) {
                    throw new BusinessException("同一字典类型下的字典值不能重复");
                }
            });
        }
    }

    /**
     * 判断字符串是否全为大写
     *
     * @param str 字符串
     * @return 结果
     */
    private boolean isContainUpperCase(String str) {
        StringBuilder buf = new StringBuilder(str);
        for (int i = 0; i < buf.length(); i++) {
            if (Character.isLowerCase(buf.charAt(i))) {
                return true;
            }
        }
        return false;
    }
}
