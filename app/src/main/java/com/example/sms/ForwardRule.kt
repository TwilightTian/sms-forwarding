package com.example.sms

import com.google.gson.annotations.SerializedName
import java.util.UUID

/**
 * 短信转发规则
 *
 * @param id         唯一标识，新增时自动生成 UUID
 * @param name       规则名称
 * @param priority   优先级，数值越小优先级越高
 * @param enabled    是否启用
 * @param monitorPhones 监听号码列表（为空时匹配所有来电）
 * @param forwardPhones 转发号码列表
 */
data class ForwardRule(
    @SerializedName("id")
    val id: String = UUID.randomUUID().toString(),
    @SerializedName("name")
    val name: String = "",
    @SerializedName("priority")
    val priority: Int = 0,
    @SerializedName("enabled")
    val enabled: Boolean = true,
    @SerializedName("monitorPhones")
    val monitorPhones: List<String> = emptyList(),
    @SerializedName("forwardPhones")
    val forwardPhones: List<String> = emptyList()
)
