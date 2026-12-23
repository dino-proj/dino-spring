// Copyright 2024 dinosdev.cn.
// SPDX-License-Identifier: Apache-2.0

package cn.dinodev.spring.core.sys.dictionary.impl;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.function.Function;

import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.StringUtils;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.PropertyAccessorFactory;

import cn.dinodev.spring.commons.response.Status;
import cn.dinodev.spring.commons.utils.Assert;
import cn.dinodev.spring.core.annotion.BindDict.DictFilds;
import cn.dinodev.spring.core.service.impl.ServiceBase;
import cn.dinodev.spring.core.sys.dictionary.DictItemEntityBase;
import cn.dinodev.spring.core.sys.dictionary.DictItemRepository;
import cn.dinodev.spring.core.sys.dictionary.DictItemVO;
import cn.dinodev.spring.core.sys.dictionary.DictionaryEntityBase;
import cn.dinodev.spring.core.sys.dictionary.DictionaryRepository;
import cn.dinodev.spring.core.sys.dictionary.DictionaryService;
import cn.dinodev.spring.core.sys.dictionary.DictionaryVO;
import cn.dinodev.spring.data.repository.DinoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

/**
 *
 * @author Cody Lu
 */

@Service("dictionaryService")
@RequiredArgsConstructor
public class DictionaryServiceImpl extends ServiceBase<DictionaryEntityBase, Long> implements DictionaryService {

  private final DictionaryRepository dictionaryRepository;

  private final DictItemRepository dictItemRepository;

  @Override
  public DinoRepository<DictionaryEntityBase, Long> repository() {
    return dictionaryRepository;
  }

  @Override
  public List<DictItemEntityBase> getKeyValueList(String key) {
    return dictItemRepository.listDictItems(key);
  }

  @Override
  public <V> void bindItemProperty(List<V> voList, String key, DictFilds field, String dictItemCodePropertyOfVO,
      String voPropertyName) {
    bindItemProperty(voList, key, field, vo -> {
      var code = PropertyAccessorFactory.forBeanPropertyAccess(vo).getPropertyValue(dictItemCodePropertyOfVO);
      return code == null ? null : code.toString();
    }, (vo, value) -> PropertyAccessorFactory.forBeanPropertyAccess(vo).setPropertyValue(voPropertyName, value));
  }

  @Override
  public <V> void bindItemProperty(List<V> voList, String key, DictFilds field,
      Function<V, String> dictItemNameGetterOfVO, BiConsumer<V, String> voSetter) {
    if (CollectionUtils.isEmpty(voList)) {
      return;
    }
    var items = itemsByCode(key);
    for (V vo : voList) {
      var item = items.get(dictItemNameGetterOfVO.apply(vo));
      if (item != null) {
        voSetter.accept(vo, switch (field) {
          case NAME -> item.getItemCode();
          case VALUE -> item.getItemLabel();
          case ICON -> item.getItemIcon();
        });
      }
    }
  }

  private Map<String, DictItemEntityBase> itemsByCode(String key) {
    var items = new HashMap<String, DictItemEntityBase>();
    dictItemRepository.listDictItems(key).forEach(item -> items.putIfAbsent(item.getItemCode(), item));
    return items;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public boolean createDictAndChildren(DictionaryVO dictVO) {
    Assert.hasText(dictVO.getKey(), Status.invalidParam("数据字典键值不能为空！"));
    requireUnusedKey(dictVO.getKey());
    var dict = newEntity();
    dict.setKey(dictVO.getKey());
    applyTo(dict, dictVO);
    dictVO.setId(save(dict).getId());
    syncItems(dict.getKey(), dictVO.getItems());
    return true;
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public boolean updateDictAndChildren(DictionaryVO dictVO) {
    var dict = dictVO.getId() == null ? null : getById(dictVO.getId());
    if (dict == null) {
      return false;
    }
    var oldKey = dict.getKey();
    if (StringUtils.isNotBlank(dictVO.getKey()) && !dictVO.getKey().equals(oldKey)) {
      requireUnusedKey(dictVO.getKey());
      dict.setKey(dictVO.getKey());
      dictItemRepository.renameKey(oldKey, dict.getKey());
    }
    applyTo(dict, dictVO);
    updateById(dict);
    syncItems(dict.getKey(), dictVO.getItems());
    return true;
  }

  private void requireUnusedKey(String key) {
    Assert.isTrue(!dictionaryRepository.existsByKey(key), Status.invalidParam("数据字典键值已存在：" + key));
  }

  /** 为 null 的字段保持不变。 */
  private static void applyTo(DictionaryEntityBase dict, DictionaryVO dictVO) {
    if (dictVO.getDescription() != null) {
      dict.setDescription(dictVO.getDescription());
    }
    if (dictVO.getDeletable() != null) {
      dict.setDeletable(dictVO.getDeletable());
    }
    if (dictVO.getEditable() != null) {
      dict.setEditable(dictVO.getEditable());
    }
  }

  /** 使字典项与 items 一致：按 item_code 匹配，已有的更新，缺少的新增，多余的删除；items 为 null 时不处理。 */
  private void syncItems(String key, @Nullable List<DictItemVO> items) {
    if (items == null) {
      return;
    }
    var existing = itemsByCode(key);
    var codes = new HashSet<String>();
    for (DictItemVO vo : items) {
      Assert.hasText(vo.getItemCode(), Status.invalidParam("数据字典项编码不能为空！"));
      Assert.isTrue(codes.add(vo.getItemCode()), Status.invalidParam("数据字典项编码重复：" + vo.getItemCode()));
      var item = existing.get(vo.getItemCode());
      if (item == null) {
        item = dictItemRepository.newEntity();
      }
      item.setKey(key);
      item.setItemCode(vo.getItemCode());
      item.setItemLabel(vo.getItemLabel());
      item.setItemIcon(vo.getItemIcon());
      item.setOrderNum(vo.getOrderNum());
      if (item.getId() == null) {
        dictItemRepository.insert(item);
      } else {
        dictItemRepository.update(item);
      }
    }
    existing.keySet().stream().filter(code -> !codes.contains(code))
        .forEach(code -> dictItemRepository.deleteDictItem(key, code));
  }

  @Override
  @Transactional(rollbackFor = Exception.class)
  public boolean deleteDictAndChildren(Long id) {
    var dict = getById(id);
    // 如果不为null，则删除其子项和自身
    if (dict != null) {
      // 删除子项
      dictItemRepository.deleteDictItems(dict.getKey());
      // 删除自身
      return removeById(id);
    }
    return false;
  }

}
