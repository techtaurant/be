package com.techtaurant.mainserver.link

import com.fasterxml.jackson.annotation.JsonProperty
import com.fasterxml.jackson.module.kotlin.jacksonObjectMapper
import com.fasterxml.jackson.module.kotlin.readValue
import com.techtaurant.mainserver.link.application.LinkUrlNormalizer
import java.io.File
import java.util.UUID
import kotlin.system.exitProcess

private class ExportedLink(
    val id: UUID,
    val url: String,
    @JsonProperty("canonical_url") val canonicalUrl: String?,
    @JsonProperty("company_ids") val companyIds: List<UUID>,
)

fun main(args: Array<String>) {
    try {
        val links = jacksonObjectMapper().readValue<List<ExportedLink>>(File(args.single()))
        val groups = links.sortedBy { it.id }.groupBy { it.canonicalUrl ?: LinkUrlNormalizer.toCanonicalUrl(it.url) }
        val duplicates = groups.values.filter { it.size > 1 }
        var fragments = 0
        var companies = 0
        var both = 0
        val details = mutableListOf<String>()
        for (group in duplicates) {
            val hasDifferentFragments = group.distinctBy { it.url.split('#', limit = 2).getOrNull(1) }.size > 1
            val hasMultipleCompanies = group.flatMapTo(mutableSetOf()) { it.companyIds }.size > 1
            if (hasDifferentFragments) fragments++
            if (hasMultipleCompanies) companies++
            if (hasDifferentFragments && hasMultipleCompanies) both++
            val reason =
                when {
                    hasDifferentFragments && hasMultipleCompanies -> "둘 다"
                    hasDifferentFragments -> "# 뒤가 다름"
                    hasMultipleCompanies -> "회사가 둘 이상"
                    else -> continue
                }
            details.add("$reason ${group.joinToString { it.id.toString() }}")
        }
        println("전체 링크 ${links.size}개, 중복 묶음 ${duplicates.size}개, 지워질 링크 ${links.size - groups.size}개")
        println("# 뒤가 다른 묶음 ${fragments}개, 회사가 둘 이상인 묶음 ${companies}개, 둘 다인 묶음 ${both}개")
        details.forEach(::println)
    } catch (_: Exception) {
        System.err.println("링크를 확인할 수 없습니다. 내보낸 JSON 파일의 경로와 형식을 확인해 주세요.")
        exitProcess(1)
    }
}
