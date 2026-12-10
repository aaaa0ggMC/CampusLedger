package com.aaaa0ggmc.campusledger.agent

import java.util.concurrent.ConcurrentHashMap

/** 授权存取。网关不关心持久化方式；默认实现是进程内内存。 */
interface GrantStore {
    fun get(agentId: String): AgentGrant?
    fun put(grant: AgentGrant)
    fun revoke(agentId: String)
    fun list(): List<AgentGrant>
}

/**
 * 进程内授权表。revoke 只打标记、不删除，这样「已撤销」和「从未授权」可以区分。
 * 同一 agentId 再次 put 会整体替换（包括把 revoked 重新设为 false）。
 */
class InMemoryGrantStore : GrantStore {
    private val grants = ConcurrentHashMap<String, AgentGrant>()

    override fun get(agentId: String): AgentGrant? = grants[agentId]

    override fun put(grant: AgentGrant) {
        grants[grant.agentId] = grant
    }

    override fun revoke(agentId: String) {
        grants.computeIfPresent(agentId) { _, grant -> grant.copy(revoked = true) }
    }

    override fun list(): List<AgentGrant> = grants.values.toList().sortedBy { it.agentId }
}
