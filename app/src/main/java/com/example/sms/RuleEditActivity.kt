package com.example.sms

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.ImageButton
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class RuleEditActivity : AppCompatActivity() {

    private lateinit var etRuleName: EditText
    private lateinit var etPriority: EditText
    private lateinit var switchEnabled: androidx.appcompat.widget.SwitchCompat
    private lateinit var llMonitorPhones: android.widget.LinearLayout
    private lateinit var llForwardPhones: android.widget.LinearLayout

    /** 编辑模式下传入的规则 id，为 null 表示新建 */
    private var editRuleId: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_rule_edit)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        supportActionBar?.title = "编辑规则"

        etRuleName = findViewById(R.id.etRuleName)
        etPriority = findViewById(R.id.etPriority)
        switchEnabled = findViewById(R.id.switchEnabled)
        llMonitorPhones = findViewById(R.id.llMonitorPhones)
        llForwardPhones = findViewById(R.id.llForwardPhones)

        findViewById<View>(R.id.btnAddMonitorPhone).setOnClickListener { addPhoneRow(llMonitorPhones) }
        findViewById<View>(R.id.btnAddForwardPhone).setOnClickListener { addPhoneRow(llForwardPhones) }
        findViewById<View>(R.id.btnSaveRule).setOnClickListener { onSaveClicked() }

        // 如果是编辑模式，加载已有数据
        editRuleId = intent.getStringExtra(EXTRA_RULE_ID)
        if (editRuleId != null) {
            loadRule(editRuleId!!)
        } else {
            // 新建模式：默认添加一个转发号码输入行
            addPhoneRow(llForwardPhones)
        }
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadRule(ruleId: String) {
        val rule = AppPrefs.getRules(this).find { it.id == ruleId } ?: return
        etRuleName.setText(rule.name)
        etPriority.setText(rule.priority.toString())
        switchEnabled.isChecked = rule.enabled

        rule.monitorPhones.forEach { phone ->
            addPhoneRow(llMonitorPhones, phone)
        }
        rule.forwardPhones.forEach { phone ->
            addPhoneRow(llForwardPhones, phone)
        }

        // 如果转发号码列表为空，至少显示一行
        if (llForwardPhones.childCount == 0) {
            addPhoneRow(llForwardPhones)
        }
    }

    private fun addPhoneRow(container: android.widget.LinearLayout, phone: String = "") {
        val row = LayoutInflater.from(this).inflate(R.layout.item_phone_row, container, false)
        val etPhone = row.findViewById<EditText>(R.id.etPhone)
        val btnRemove = row.findViewById<ImageButton>(R.id.btnRemove)
        etPhone.setText(phone)
        btnRemove.setOnClickListener {
            container.removeView(row)
            // 转发号码至少保留一行
            if (container.id == R.id.llForwardPhones && container.childCount == 0) {
                addPhoneRow(container)
            }
        }
        container.addView(row)
    }

    private fun collectPhones(container: android.widget.LinearLayout): List<String> {
        return (0 until container.childCount).mapNotNull { i ->
            val row = container.getChildAt(i)
            val et = row.findViewById<EditText>(R.id.etPhone)
            et.text.toString().trim().takeIf { it.isNotEmpty() }
        }
    }

    private fun onSaveClicked() {
        val name = etRuleName.text.toString().trim()
        val priorityStr = etPriority.text.toString().trim()
        val enabled = switchEnabled.isChecked
        val monitorPhones = collectPhones(llMonitorPhones)
        val forwardPhones = collectPhones(llForwardPhones)

        if (forwardPhones.isEmpty()) {
            Toast.makeText(this, "至少需要添加一个转发号码", Toast.LENGTH_SHORT).show()
            return
        }

        val priority = priorityStr.toIntOrNull() ?: 0

        val rule = ForwardRule(
            id = editRuleId ?: java.util.UUID.randomUUID().toString(),
            name = name.ifEmpty { "未命名规则" },
            priority = priority,
            enabled = enabled,
            monitorPhones = monitorPhones,
            forwardPhones = forwardPhones
        )

        if (editRuleId != null) {
            AppPrefs.updateRule(this, rule)
        } else {
            AppPrefs.addRule(this, rule)
        }

        hideKeyboard()
        Toast.makeText(this, "规则已保存", Toast.LENGTH_SHORT).show()
        setResult(RESULT_OK)
        finish()
    }

    private fun hideKeyboard() {
        currentFocus?.let {
            val imm = getSystemService(InputMethodManager::class.java)
            imm.hideSoftInputFromWindow(it.windowToken, 0)
        }
    }

    companion object {
        const val EXTRA_RULE_ID = "rule_id"
    }
}
