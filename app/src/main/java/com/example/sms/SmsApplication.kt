package com.example.sms

import android.app.Application
import android.util.Log

class SmsApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            Log.e("SmsCrash", "未捕获异常 thread=${thread.name}", throwable)
            defaultHandler?.uncaughtException(thread, throwable)
        }
        Log.d("SmsApp", "Application 启动完成")
    }
}
