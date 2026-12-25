package com.example.utils

import com.example.model.DnsRecordSpec
import com.example.model.DomainKind
import java.util.Locale

object DomainDnsHelper {

    // Official GitHub Pages IPv4 addresses (A records) for apex domains
    val GITHUB_PAGES_IPV4 = listOf(
        "185.199.108.153",
        "185.199.109.153",
        "185.199.110.153",
        "185.199.111.153"
    )

    // Official GitHub Pages IPv6 addresses (AAAA records) for apex domains
    val GITHUB_PAGES_IPV6 = listOf(
        "2606:50c0:8000::153",
        "2606:50c0:8001::153",
        "2606:50c0:8002::153",
        "2606:50c0:8003::153"
    )

    // Common multi-label public suffixes to distinguish apex vs subdomain accurately
    private val MULTI_PART_TLDS = setOf(
        "co.uk", "org.uk", "ac.uk", "gov.uk", "me.uk", "net.uk",
        "com.au", "net.au", "org.au", "edu.au", "gov.au",
        "com.sa", "net.sa", "org.sa", "edu.sa", "gov.sa",
        "com.eg", "net.eg", "org.eg", "edu.eg", "gov.eg",
        "co.jp", "ne.jp", "or.jp", "ac.jp", "go.jp",
        "com.br", "net.br", "org.br",
        "com.tr", "org.tr", "net.tr",
        "com.mx", "org.mx",
        "co.in", "net.in", "org.in",
        "co.nz", "org.nz", "net.nz",
        "co.za", "org.za",
        "com.sg", "com.hk", "com.tw", "com.cn",
        "com.ae", "net.ae", "org.ae",
        "com.jo", "com.kw", "com.qa", "com.bh", "com.om", "com.iq", "com.ma", "com.tn", "com.dz", "com.lb"
    )

    private val LABEL_REGEX = Regex("^[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?$")
    private val IPV4_ONLY_REGEX = Regex("^\\d{1,3}(?:\\.\\d{1,3}){3}$")
    private val SECRET_NAME_REGEX = Regex("^[A-Z_][A-Z0-9_]*$")

    fun normalizeDomain(raw: String): String {
        return raw.trim().lowercase(Locale.ROOT).trimEnd('.')
    }

    fun isValidDomain(raw: String): Boolean {
        val domain = normalizeDomain(raw)
        if (domain.isBlank() || domain.length > 253) return false
        if (domain.contains("://") || domain.contains('/') || domain.contains('?') ||
            domain.contains('#') || domain.contains(':') || domain.contains(' ')
        ) {
            return false
        }
        if (IPV4_ONLY_REGEX.matches(domain)) return false
        val labels = domain.split('.')
        if (labels.size < 2) return false
        if (labels.last().length < 2 || labels.last().all { it.isDigit() }) return false
        return labels.all { LABEL_REGEX.matches(it) }
    }

    fun classifyDomain(raw: String): DomainKind {
        val domain = normalizeDomain(raw)
        if (!isValidDomain(domain)) return DomainKind.INVALID
        val labels = domain.split('.')
        val lastTwo = if (labels.size >= 2) "${labels[labels.size - 2]}.${labels.last()}" else ""
        val baseLabelCount = if (MULTI_PART_TLDS.contains(lastTwo)) 3 else 2
        return if (labels.size <= baseLabelCount) DomainKind.APEX else DomainKind.SUBDOMAIN
    }

    /**
     * Returns strictly the DNS records appropriate for the domain type:
     * - Apex domain: A + AAAA records pointing to GitHub Pages IPs (never CNAME)
     * - Subdomain: CNAME record pointing to `<owner>.github.io` (never A/AAAA)
     */
    fun requiredDnsRecords(rawDomain: String, repoOwner: String): List<DnsRecordSpec> {
        val domain = normalizeDomain(rawDomain)
        val kind = classifyDomain(domain)
        val cleanOwner = repoOwner.trim().lowercase(Locale.ROOT)
        return when (kind) {
            DomainKind.APEX -> {
                val aRecords = GITHUB_PAGES_IPV4.map { ip ->
                    DnsRecordSpec(type = "A", host = "@", value = ip, note = domain)
                }
                val aaaaRecords = GITHUB_PAGES_IPV6.map { ip ->
                    DnsRecordSpec(type = "AAAA", host = "@", value = ip, note = domain)
                }
                aRecords + aaaaRecords
            }
            DomainKind.SUBDOMAIN -> {
                val hostLabel = extractSubdomainHost(domain)
                listOf(
                    DnsRecordSpec(
                        type = "CNAME",
                        host = hostLabel,
                        value = "$cleanOwner.github.io",
                        note = domain
                    )
                )
            }
            DomainKind.INVALID -> emptyList()
        }
    }

    private fun extractSubdomainHost(normalizedDomain: String): String {
        val labels = normalizedDomain.split('.')
        val lastTwo = if (labels.size >= 2) "${labels[labels.size - 2]}.${labels.last()}" else ""
        val baseLabelCount = if (MULTI_PART_TLDS.contains(lastTwo)) 3 else 2
        val hostCount = (labels.size - baseLabelCount).coerceAtLeast(1)
        return labels.take(hostCount).joinToString(".")
    }

    /**
     * Validates GitHub Actions secret and variable names.
     * Rules: uppercase ASCII, digits, or underscore; cannot start with a digit or `GITHUB_`.
     */
    fun isValidActionsName(name: String): Boolean {
        val trimmed = name.trim()
        if (trimmed.isBlank() || trimmed.length > 100) return false
        if (trimmed.startsWith("GITHUB_", ignoreCase = true)) return false
        return SECRET_NAME_REGEX.matches(trimmed)
    }
}
