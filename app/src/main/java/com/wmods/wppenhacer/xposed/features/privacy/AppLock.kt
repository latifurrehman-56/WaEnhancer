package com.wmods.wppenhacer.xposed.features.privacy

import android.app.Activity
import android.app.Dialog
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.wmods.wppenhacer.utils.AppLockUtils
import com.wmods.wppenhacer.xposed.core.Feature
import com.wmods.wppenhacer.xposed.core.WppCore
import com.wmods.wppenhacer.xposed.core.WppCore.ActivityChangeState.ChangeType
import java.util.Collections

class AppLock(classLoader: ClassLoader, preferences: SharedPreferences) :
    Feature(classLoader, preferences) {

    private val startedActivities = Collections.synchronizedSet(HashSet<Int>())

    @Volatile
    private var isUnlocked = false

    @Volatile
    private var lastBackgroundElapsedMs = 0L

    private var activeDialog: Dialog? = null
    private var activeDialogActivityId = 0

    override fun doHook() {
        WppCore.addListenerActivity { activity, type ->
            val enabled = xprefs.getBoolean(AppLockUtils.PREF_ENABLED, false)
            val pinHash = xprefs.getString(AppLockUtils.PREF_PIN_HASH, null)

            if (!enabled || pinHash.isNullOrBlank()) {
                isUnlocked = false
                lastBackgroundElapsedMs = 0L
                dismissActiveDialog(activity)
                return@addListenerActivity
            }

            if (activity.intent?.getBooleanExtra("contact_mode", false) == true) {
                return@addListenerActivity
            }

            val activityId = System.identityHashCode(activity)
            val timeoutMs = (xprefs.getString(AppLockUtils.PREF_TIMEOUT, "0")?.toLongOrNull() ?: 0L) * 1000L

            when (type) {
                ChangeType.STARTED -> {
                    val wasInBackground = startedActivities.isEmpty()
                    startedActivities.add(activityId)
                    if (wasInBackground && isUnlocked) {
                        val expired = timeoutMs <= 0L ||
                            (lastBackgroundElapsedMs > 0L &&
                                SystemClock.elapsedRealtime() - lastBackgroundElapsedMs >= timeoutMs)
                        if (expired) {
                            isUnlocked = false
                        }
                    }
                }

                ChangeType.RESUMED -> {
                    if (!isUnlocked) {
                        activity.runOnUiThread { showLockDialog(activity, pinHash) }
                    } else {
                        dismissActiveDialog(activity)
                    }
                }

                ChangeType.ENDED -> {
                    startedActivities.remove(activityId)
                    dismissIfOwnedBy(activityId)
                    if (startedActivities.isEmpty() && !activity.isChangingConfigurations) {
                        lastBackgroundElapsedMs = SystemClock.elapsedRealtime()
                        if (timeoutMs <= 0L) {
                            isUnlocked = false
                        }
                    }
                }

                ChangeType.DESTROYED -> {
                    startedActivities.remove(activityId)
                    dismissIfOwnedBy(activityId)
                }

                else -> Unit
            }
        }
    }

    private fun showLockDialog(activity: Activity, expectedHash: String) {
        if (activity.isFinishing || activity.isDestroyed) return
        val activityId = System.identityHashCode(activity)
        if (activeDialog?.isShowing == true && activeDialogActivityId == activityId) return

        dismissActiveDialog(null)

        val isDark = (activity.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        val themeRes = if (isDark) {
            android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen
        } else {
            android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen
        }

        val bgColor = if (isDark) Color.parseColor("#111B21") else Color.parseColor("#FFFFFF")
        val cardColor = if (isDark) Color.parseColor("#1F2C34") else Color.parseColor("#F5F6F7")
        val titleColor = if (isDark) Color.parseColor("#E9EDEF") else Color.parseColor("#111B21")
        val subtitleColor = if (isDark) Color.parseColor("#8696A0") else Color.parseColor("#667781")
        val inputBgColor = if (isDark) Color.parseColor("#111B21") else Color.parseColor("#FFFFFF")
        val accentColor = Color.parseColor("#25D366")
        val errorColor = Color.parseColor("#EF5350")

        fun dp(value: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            value.toFloat(),
            activity.resources.displayMetrics
        ).toInt()

        val root = FrameLayout(activity).apply {
            setBackgroundColor(bgColor)
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        }

        val card = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(28), dp(32), dp(28), dp(28))
            background = GradientDrawable().apply {
                setColor(cardColor)
                cornerRadius = dp(20).toFloat()
            }
            layoutParams = FrameLayout.LayoutParams(
                dp(340),
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            ).apply {
                marginStart = dp(20)
                marginEnd = dp(20)
            }
        }

        val titleView = TextView(activity).apply {
            text = "WhatsApp Locked"
            textSize = 22f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(titleColor)
            gravity = Gravity.CENTER
        }

        val subtitleView = TextView(activity).apply {
            text = "Enter your PIN to unlock"
            textSize = 14f
            setTextColor(subtitleColor)
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, dp(20))
        }

        val pinInput = EditText(activity).apply {
            hint = "PIN"
            setHintTextColor(subtitleColor)
            setTextColor(titleColor)
            textSize = 18f
            gravity = Gravity.CENTER
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            imeOptions = EditorInfo.IME_ACTION_DONE
            filters = arrayOf(InputFilter.LengthFilter(12))
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                setColor(inputBgColor)
                cornerRadius = dp(12).toFloat()
                setStroke(dp(1), accentColor)
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }

        val errorView = TextView(activity).apply {
            text = "Incorrect PIN"
            textSize = 13f
            setTextColor(errorColor)
            gravity = Gravity.CENTER
            visibility = View.GONE
            setPadding(0, dp(10), 0, 0)
        }

        val unlockButton = Button(activity).apply {
            text = "Unlock"
            isAllCaps = false
            textSize = 15f
            setTypeface(typeface, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(accentColor)
                cornerRadius = dp(12).toFloat()
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(48)
            ).apply {
                topMargin = dp(18)
            }
        }

        card.addView(titleView)
        card.addView(subtitleView)
        card.addView(pinInput)
        card.addView(errorView)
        card.addView(unlockButton)
        root.addView(card)

        val dialog = Dialog(activity, themeRes).apply {
            setContentView(root)
            setCancelable(false)
            setCanceledOnTouchOutside(false)
            window?.setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            window?.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }

        fun attemptUnlock() {
            val entered = pinInput.text?.toString().orEmpty()
            if (entered.isNotEmpty() && AppLockUtils.sha256(entered).equals(expectedHash, ignoreCase = true)) {
                isUnlocked = true
                lastBackgroundElapsedMs = 0L
                val imm = activity.getSystemService(InputMethodManager::class.java)
                imm?.hideSoftInputFromWindow(pinInput.windowToken, 0)
                dismissActiveDialog(activity)
            } else {
                errorView.visibility = View.VISIBLE
                pinInput.setText("")
                pinInput.requestFocus()
            }
        }

        unlockButton.setOnClickListener { attemptUnlock() }
        pinInput.setOnEditorActionListener { _, actionId, event ->
            val isEnter = event != null &&
                event.keyCode == KeyEvent.KEYCODE_ENTER &&
                event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_DONE || isEnter) {
                attemptUnlock()
                true
            } else {
                false
            }
        }

        dialog.setOnKeyListener { _, keyCode, event ->
            if (keyCode == KeyEvent.KEYCODE_BACK) {
                if (event.action == KeyEvent.ACTION_UP) {
                    activity.moveTaskToBack(true)
                }
                true
            } else {
                false
            }
        }

        activeDialog = dialog
        activeDialogActivityId = activityId
        dialog.show()
        pinInput.requestFocus()
    }

    private fun dismissIfOwnedBy(activityId: Int) {
        if (activeDialogActivityId == activityId) {
            dismissActiveDialog(null)
        }
    }

    private fun dismissActiveDialog(activity: Activity?) {
        val dialog = activeDialog ?: return
        activeDialog = null
        activeDialogActivityId = 0
        val dismissBlock = Runnable {
            runCatching {
                if (dialog.isShowing) {
                    dialog.dismiss()
                }
            }
        }
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
            activity.runOnUiThread(dismissBlock)
        } else {
            dismissBlock.run()
        }
    }

    override fun getPluginName(): String = "App Lock"
}
