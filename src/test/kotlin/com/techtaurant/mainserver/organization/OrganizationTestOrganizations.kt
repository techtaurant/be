package com.techtaurant.mainserver.organization

import com.techtaurant.mainserver.organization.entity.Organization
import com.techtaurant.mainserver.organization.infrastructure.out.OrganizationRepository

// 조직 테스트마다 같은 조직 저장 코드를 복사하지 않으려고 한 곳에 둔다.
fun OrganizationRepository.saveTestOrganization(name: String = "테크식당"): Organization =
    save(Organization(name = name, description = null, logoAttachmentId = null))
