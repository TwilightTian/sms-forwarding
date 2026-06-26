package com.example.sms

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.app.ActivityCompat
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView

class MainActivity : AppCompatActivity() {

    private val tag = "SmsMain"

    private lateinit var tvServiceStatus: TextView
    private lateinit var tvEmptyHint: TextView
    private lateinit var rvRules: RecyclerView
    private lateinit var ruleAdapter: RuleAdapter

    private val permissions: Array<String> = buildList {
        add(android.Manifest.permission.READ_SMS)
        add(android.Manifest.permission.SEND_SMS)
        add(android.Manifest.permission.RECEIVE_SMS)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }.toTypedArray()

    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        results.forEach { (perm, granted) -> Log.d(tag, "权限结果: $perm = $granted") }
        if (results.values.all { it }) onPermissionsGranted()
        else {
            Log.w(tag, "部分权限被拒绝")
            Toast.makeText(this, "必须开启所有短信权限", Toast.LENGTH_SHORT).show()
        }
    }

    private val ruleEditLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            refreshRules()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        Log.d(tag, "onCreate: SDK=${Build.VERSION.SDK_INT}, device=${Build.MANUFACTURER} ${Build.MODEL}")
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvServiceStatus = findViewById(R.id.tvServiceStatus)
        tvEmptyHint = findViewById(R.id.tvEmptyHint)
        rvRules = findViewById(R.id.rvRules)

        ruleAdapter = RuleAdapter(
            onToggle = { rule, enabled ->
                val updated = rule.copy(enabled = enabled)
                AppPrefs.updateRule(this, updated)
                refreshRules()
            },
            onEdit = { rule ->
                val intent = Intent(this, RuleEditActivity::class.java)
                intent.putExtra(RuleEditActivity.EXTRA_RULE_ID, rule.id)
                ruleEditLauncher.launch(intent)
            },
            onDelete = { rule ->
                AlertDialog.Builder(this)
                    .setTitle("删除规则")
                    .setMessage("确定删除规则「${rule.name}」吗？")
                    .setPositiveButton("删除") { _, _ ->
                        AppPrefs.deleteRule(this, rule.id)
                        refreshRules()
                    }
                    .setNegativeButton("取消", null)
                    .show()
            }
        )

        rvRules.layoutManager = LinearLayoutManager(this)
        rvRules.adapter = ruleAdapter

        findViewById<View>(R.id.btnAddRule).setOnClickListener {
            val intent = Intent(this, RuleEditActivity::class.java)
            ruleEditLauncher.launch(intent)
        }

        findViewById<View>(R.id.btnStartService).setOnClickListener {
            if (!AppPrefs.isConfigured(this)) {
                Toast.makeText(this, "请先添加至少一条含有转发号码的规则", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            if (hasPermissions()) startForwardingService()
            else permissionLauncher.launch(permissions)
        }

        if (!hasPermissions()) {
            Log.d(tag, "权限不足，发起请求")
            permissionLauncher.launch(permissions)
        } else {
            Log.d(tag, "权限已全部授予")
            updateServiceStatus(running = true)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshRules()
    }

    private fun refreshRules() {
        val rules = AppPrefs.getRules(this)
        ruleAdapter.submitList(rules)
        tvEmptyHint.visibility = if (rules.isEmpty()) View.VISIBLE else View.GONE
        rvRules.visibility = if (rules.isEmpty()) View.GONE else View.VISIBLE
    }

    private fun onPermissionsGranted() {
        Log.d(tag, "所有权限已授予")
        updateServiceStatus(running = true)
        if (AppPrefs.isConfigured(this)) {
            startForwardingService()
            promptBatteryOptimization()
        } else {
            Toast.makeText(this, "请先添加转发规则", Toast.LENGTH_LONG).show()
        }
    }

    private fun startForwardingService() {
        if (!AppPrefs.isConfigured(this)) {
            Log.w(tag, "未配置规则，不启动服务")
            return
        }
        val intent = Intent(this, SmsForwardingService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(intent)
        else startService(intent)
        Log.d(tag, "转发服务已启动")
        updateServiceStatus(running = true)
    }

    private fun updateServiceStatus(running: Boolean) {
        tvServiceStatus.text = if (running) "● 服务运行中" else "● 服务未启动"
        tvServiceStatus.setTextColor(
            if (running) 0xFF388E3C.toInt() else 0xFF9E9E9E.toInt()
        )
    }

    private fun hasPermissions() = permissions.all {
        ActivityCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }

    private fun promptBatteryOptimization() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return
        try {
            AlertDialog.Builder(this)
                .setTitle("后台运行设置")
                .setMessage("为确保 App 关闭后仍能自动转发短信，请在下一个界面中选择「不限制」或「允许后台活动」。")
                .setPositiveButton("去设置") { _, _ ->
                    try {
                        startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:$packageName")
                        })
                    } catch (e: Exception) {
                        Log.w(tag, "精确跳转失败", e)
                        startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                    }
                }
                .setNegativeButton("跳过", null)
                .show()
        } catch (e: Exception) {
            Log.e(tag, "AlertDialog 创建失败", e)
        }
    }

    // ---------- RecyclerView Adapter ----------

    inner class RuleAdapter(
        private val onToggle: (ForwardRule, Boolean) -> Unit,
        private val onEdit: (ForwardRule) -> Unit,
        private val onDelete: (ForwardRule) -> Unit
    ) : RecyclerView.Adapter<RuleAdapter.VH>() {

        private var items: List<ForwardRule> = emptyList()

        fun submitList(list: List<ForwardRule>) {
            items = list
            notifyDataSetChanged()
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): VH {
            val view = LayoutInflater.from(parent.context)
                .inflate(R.layout.item_rule_card, parent, false)
            return VH(view)
        }

        override fun onBindViewHolder(holder: VH, position: Int) {
            val rule = items[position]
            holder.bind(rule)
        }

        override fun getItemCount() = items.size

        inner class VH(view: View) : RecyclerView.ViewHolder(view) {
            private val tvRuleName: TextView = view.findViewById(R.id.tvRuleName)
            private val tvPriority: TextView = view.findViewById(R.id.tvPriority)
            private val tvMonitorPhones: TextView = view.findViewById(R.id.tvMonitorPhones)
            private val tvForwardPhones: TextView = view.findViewById(R.id.tvForwardPhones)
            private val switchEnabled: SwitchCompat = view.findViewById(R.id.switchRuleEnabled)
            private val tvEdit: TextView = view.findViewById(R.id.tvEdit)
            private val tvDelete: TextView = view.findViewById(R.id.tvDelete)

            fun bind(rule: ForwardRule) {
                tvRuleName.text = rule.name
                tvPriority.text = "优先级：${rule.priority}"

                val monitorText = if (rule.monitorPhones.isEmpty()) "所有号码" else rule.monitorPhones.joinToString(", ")
                tvMonitorPhones.text = "监听号码：$monitorText"

                tvForwardPhones.text = "转发号码：${rule.forwardPhones.joinToString(", ")}"

                switchEnabled.setOnCheckedChangeListener(null)
                switchEnabled.isChecked = rule.enabled
                switchEnabled.setOnCheckedChangeListener { _, isChecked ->
                    onToggle(rule, isChecked)
                }

                tvEdit.setOnClickListener { onEdit(rule) }
                tvDelete.setOnClickListener { onDelete(rule) }
            }
        }
    }
}
