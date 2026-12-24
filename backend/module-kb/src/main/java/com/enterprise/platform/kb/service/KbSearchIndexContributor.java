package com.enterprise.platform.kb.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.kb.entity.KbDocEntity;
import com.enterprise.platform.kb.entity.KbSpaceEntity;
import com.enterprise.platform.kb.mapper.KbDocMapper;
import com.enterprise.platform.kb.mapper.KbSpaceMapper;
import com.enterprise.platform.search.dto.SearchDocument;
import com.enterprise.platform.search.service.SearchIndexContributor;
import com.enterprise.platform.search.service.SearchIndexService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/** Rebuild contributor: indexes every PUBLISHED knowledge document of the tenant. */
@Component
public class KbSearchIndexContributor implements SearchIndexContributor {

  private final KbSpaceMapper spaceMapper;
  private final KbDocMapper docMapper;
  private final KbAccess access;
  private final SearchIndexService searchIndexService;

  public KbSearchIndexContributor(
      KbSpaceMapper spaceMapper,
      KbDocMapper docMapper,
      KbAccess access,
      SearchIndexService searchIndexService) {
    this.spaceMapper = spaceMapper;
    this.docMapper = docMapper;
    this.access = access;
    this.searchIndexService = searchIndexService;
  }

  @Override
  public String name() {
    return "knowledge-base";
  }

  @Override
  public int rebuild(long tenantId) {
    Map<Long, KbSpaceEntity> spaces = new HashMap<>();
    for (KbSpaceEntity space :
        spaceMapper.selectList(new QueryWrapper<KbSpaceEntity>().eq("tenant_id", tenantId))) {
      spaces.put(space.getId(), space);
    }
    List<KbDocEntity> docs =
        docMapper.selectList(
            new QueryWrapper<KbDocEntity>().eq("tenant_id", tenantId).eq("status", "PUBLISHED"));
    int indexed = 0;
    for (KbDocEntity doc : docs) {
      KbSpaceEntity space = spaces.get(doc.getSpaceId());
      if (space == null || !"DOC".equals(doc.getDocType())) continue;
      SearchDocument searchDocument = access.toSearchDocument(space, doc);
      searchIndexService.index(searchDocument);
      indexed++;
    }
    return indexed;
  }
}
