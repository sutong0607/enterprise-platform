package com.enterprise.platform.crm.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.enterprise.platform.crm.entity.CrmCustomerEntity;
import com.enterprise.platform.crm.entity.CrmOpportunityEntity;
import com.enterprise.platform.crm.mapper.CrmCustomerMapper;
import com.enterprise.platform.crm.mapper.CrmOpportunityMapper;
import com.enterprise.platform.search.service.SearchIndexContributor;
import com.enterprise.platform.search.service.SearchIndexService;
import org.springframework.stereotype.Component;

/** Rebuild contributor: indexes all live customers and opportunities of the tenant. */
@Component
public class CrmSearchIndexContributor implements SearchIndexContributor {

  private final CrmCustomerMapper customerMapper;
  private final CrmOpportunityMapper opportunityMapper;
  private final SearchIndexService searchIndexService;

  public CrmSearchIndexContributor(
      CrmCustomerMapper customerMapper,
      CrmOpportunityMapper opportunityMapper,
      SearchIndexService searchIndexService) {
    this.customerMapper = customerMapper;
    this.opportunityMapper = opportunityMapper;
    this.searchIndexService = searchIndexService;
  }

  @Override
  public String name() {
    return "crm";
  }

  @Override
  public int rebuild(long tenantId) {
    int indexed = 0;
    for (CrmCustomerEntity customer :
        customerMapper.selectList(
            new QueryWrapper<CrmCustomerEntity>().eq("tenant_id", tenantId))) {
      searchIndexService.index(CrmSearchSync.customerDocument(customer));
      indexed++;
    }
    for (CrmOpportunityEntity opportunity :
        opportunityMapper.selectList(
            new QueryWrapper<CrmOpportunityEntity>().eq("tenant_id", tenantId))) {
      searchIndexService.index(CrmSearchSync.opportunityDocument(opportunity));
      indexed++;
    }
    return indexed;
  }
}
