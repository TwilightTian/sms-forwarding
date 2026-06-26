package com.example.sms

import android.content.Context
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

object AppPrefs {

    private const val PREFS_NAME = "sms_config"
    private const val KEY_MONITOR_PHONE = "monitor_phone"
    private const val KEY_RECEIVER_PHONE = "receiver_phone"
    private const val KEY_RULES = "forward_rules"
    private const val KEY_MIGRATED = "rules_migrated"

    private val gson = Gson()

    // ---------- 旧版单号码接口（向后兼容） ----------

    fun getMonitorPhone(context: Context): String =
        prefs(context).getString(KEY_MONITOR_PHONE, "") ?: ""

    fun getReceiverPhone(context: Context): String =
        prefs(context).getString(KEY_RECEIVER_PHONE, "") ?: ""

    fun save(context: Context, monitorPhone: String, receiverPhone: String) {
        prefs(context).edit()
            .putString(KEY_MONITOR_PHONE, monitorPhone.trim())
            .putString(KEY_RECEIVER_PHONE, receiverPhone.trim())
            .apply()
    }

    // ---------- 多规则接口 ----------

    /** 获取所有规则，按优先级升序排列 */
    fun getRules(context: Context): List<ForwardRule> {
        migrateIfNeeded(context)
        val json = prefs(context).getString(KEY_RULES, null) ?: return emptyList()
        val type = object : TypeToken<List<ForwardRule>>() {}.type
        return try {
            gson.fromJson<List<ForwardRule>>(json, type)
                .sortedBy { it.priority }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** 保存所有规则 */
    fun saveRules(context: Context, rules: List<ForwardRule>) {
        val sorted = rules.sortedBy { it.priority }
        prefs(context).edit()
            .putString(KEY_RULES, gson.toJson(sorted))
            .apply()
    }

    /** 添加一条规则 */
    fun addRule(context: Context, rule: ForwardRule) {
        val rules = getRules(context).toMutableList()
        rules.add(rule)
        saveRules(context, rules)
    }

    /** 更新一条规则（按 id 匹配） */
    fun updateRule(context: Context, rule: ForwardRule) {
        val rules = getRules(context).map {
            if (it.id == rule.id) rule else it
        }
        saveRules(context, rules)
    }

    /** 删除一条规则 */
    fun deleteRule(context: Context, ruleId: String) {
        val rules = getRules(context).filter { it.id != ruleId }
        saveRules(context, rules)
    }

    /** 是否有至少一条启用的规则 */
    fun isConfigured(context: Context): Boolean {
        migrateIfNeeded(context)
        return getRules(context).any { it.enabled && it.forwardPhones.isNotEmpty() }
    }

    /** 获取所有启用的规则，按优先级升序 */
    fun getEnabledRules(context: Context): List<ForwardRule> =
        getRules(context).filter { it.enabled }

    /**
     * 将旧版单号码配置迁移为规则
     * 仅在首次发现旧配置且未迁移时执行一次
     */
    private fun migrateIfNeeded(context: Context) {
        val p = prefs(context)
        if (p.getBoolean(KEY_MIGRATED, false)) return

        val monitor = p.getString(KEY_MONITOR_PHONE, "") ?: ""
        val receiver = p.getString(KEY_RECEIVER_PHONE, "") ?: ""

        if (receiver.isNotEmpty()) {
            val rule = ForwardRule(
                name = "默认规则",
                priority = 0,
                enabled = true,
                monitorPhones = if (monitor.isNotEmpty()) listOf(monitor) else emptyList(),
                forwardPhones = listOf(receiver)
            )
            p.edit()
                .putString(KEY_RULES, gson.toJson(listOf(rule)))
                .putBoolean(KEY_MIGRATED, true)
                .apply()
        } else {
            p.edit().putBoolean(KEY_MIGRATED, true).apply()
        }
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
