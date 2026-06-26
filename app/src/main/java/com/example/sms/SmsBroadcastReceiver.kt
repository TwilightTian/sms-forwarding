package com.example.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SmsMessage
import android.telephony.SubscriptionManager
import android.util.Log

class SmsBroadcastReceiver : BroadcastReceiver() {

    private val tag = "SmsReceiver"

    override fun onReceive(context: Context, intent: Intent) {
        Log.d(tag, "onReceive: action=${intent.action}")
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val rules = AppPrefs.getEnabledRules(context)
        if (rules.isEmpty()) {
            Log.w(tag, "没有启用的规则，跳过转发")
            return
        }

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) {
            Log.w(tag, "getMessagesFromIntent 返回空")
            return
        }

        val incomingMessages = buildIncomingMessages(messages)
        Log.d(tag, "收到 ${messages.size} 个短信片段，合并后短信数=${incomingMessages.size}，启用的规则数=${rules.size}")

        incomingMessages.forEach { incoming ->
            Log.d(tag, "发件人=${incoming.sender}, 内容长度=${incoming.body.length}")

            // 按优先级遍历规则，找到第一个匹配的规则就转发
            for (rule in rules) {
                if (matchesRule(incoming.sender, rule)) {
                    Log.d(tag, "匹配规则「${rule.name}」(优先级=${rule.priority})，开始转发")
                    for (forwardPhone in rule.forwardPhones) {
                        forwardSms(context, incoming.sender, incoming.body, forwardPhone)
                    }
                    break  // 匹配到最高优先级规则后停止
                }
            }
        }
    }

    /**
     * Android 会把长短信的多个 PDU 放在同一次广播里；这里先合并，避免只转发某一段正文。
     */
    private fun buildIncomingMessages(messages: Array<SmsMessage>): List<IncomingMessage> {
        val groupedMessages = linkedMapOf<SmsGroupKey, MutableList<SmsMessage>>()

        messages.forEach { sms ->
            val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: ""
            val key = SmsGroupKey(sender, sms.timestampMillis)
            groupedMessages.getOrPut(key) { mutableListOf() }.add(sms)
        }

        return groupedMessages.map { (key, parts) ->
            val body = parts.joinToString(separator = "") { sms ->
                sms.displayMessageBody ?: sms.messageBody ?: ""
            }
            IncomingMessage(key.sender, body)
        }
    }

    /**
     * 判断发件人是否匹配规则
     * - 规则监听号码为空：匹配所有来电
     * - 规则监听号码非空：发件人需匹配任一监听号码（尾号匹配）
     */
    private fun matchesRule(sender: String, rule: ForwardRule): Boolean {
        if (rule.monitorPhones.isEmpty()) return true
        return rule.monitorPhones.any { monitor ->
            phoneMatches(sender, monitor)
        }
    }

    // 尾号匹配：+8610086 和 10086 视为同一号码
    private fun phoneMatches(sender: String, monitor: String): Boolean {
        val s = sender.replace(Regex("[^0-9]"), "")
        val m = monitor.replace(Regex("[^0-9]"), "")
        return s.endsWith(m) || m.endsWith(s)
    }

    private fun forwardSms(context: Context, sender: String, body: String, receiverPhone: String) {
        Log.d(tag, "开始转发 -> $receiverPhone")
        try {
            val smsManager = getDefaultSimSmsManager(context)
            val text = "来自：$sender\n内容：$body"
            if (text.length > 160) {
                Log.d(tag, "消息超 160 字符，使用 sendMultipartTextMessage")
                val parts = smsManager.divideMessage(text)
                smsManager.sendMultipartTextMessage(receiverPhone, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(receiverPhone, null, text, null, null)
            }
            Log.d(tag, "转发成功")
        } catch (e: Exception) {
            Log.e(tag, "转发失败", e)
        }
    }

    private fun getDefaultSimSmsManager(context: Context): SmsManager {
        val smsSub  = SubscriptionManager.getDefaultSmsSubscriptionId()
        val dataSub = SubscriptionManager.getDefaultDataSubscriptionId()
        val defSub  = SubscriptionManager.getDefaultSubscriptionId()
        Log.d(tag, "订阅 ID: sms=$smsSub, data=$dataSub, default=$defSub")

        val subId = sequenceOf(smsSub, dataSub, defSub)
            .firstOrNull { it != SubscriptionManager.INVALID_SUBSCRIPTION_ID }

        if (subId == null) {
            Log.w(tag, "所有订阅 ID 均无效，使用系统默认 SmsManager")
            return getFallbackSmsManager(context)
        }

        Log.d(tag, "使用订阅 ID: $subId")
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.getSystemService(SmsManager::class.java).createForSubscriptionId(subId)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getSmsManagerForSubscriptionId(subId)
        }
    }

    private fun getFallbackSmsManager(context: Context): SmsManager =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        }

    private data class IncomingMessage(
        val sender: String,
        val body: String
    )

    private data class SmsGroupKey(
        val sender: String,
        val timestampMillis: Long
    )
}
