package com.wmods.wppenhacer.ui.fragments

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.text.InputFilter
import android.text.InputType
import android.util.TypedValue
import android.view.View
import android.widget.EditText
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.core.content.edit
import androidx.preference.Preference
import androidx.preference.PreferenceManager
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.wmods.wppenhacer.R
import com.wmods.wppenhacer.preference.ContactPickerPreference
import com.wmods.wppenhacer.ui.fragments.base.BasePreferenceFragment
import com.wmods.wppenhacer.utils.AppLockUtils
import rikka.material.preference.MaterialSwitchPreference

class PrivacyFragment : BasePreferenceFragment() {
    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        setPreferencesFromResource(R.xml.fragment_privacy, rootKey)
        setupAppLockPreferences()
    }

    private fun setupAppLockPreferences() {
        val prefs = PreferenceManager.getDefaultSharedPreferences(requireContext())
        val enabledPref = findPreference<MaterialSwitchPreference>(AppLockUtils.PREF_ENABLED)
        val pinPref = findPreference<Preference>(AppLockUtils.PREF_PIN_BUTTON)

        fun refreshPinSummary() {
            val hasPin = !prefs.getString(AppLockUtils.PREF_PIN_HASH, null).isNullOrBlank()
            pinPref?.setSummary(
                if (hasPin) R.string.wa_applock_pin_set_sum else R.string.wa_applock_pin_unset_sum
            )
        }

        refreshPinSummary()

        enabledPref?.setOnPreferenceChangeListener { _, newValue ->
            val enabling = newValue as? Boolean ?: false
            if (enabling && prefs.getString(AppLockUtils.PREF_PIN_HASH, null).isNullOrBlank()) {
                showSetPinDialog(enableOnSave = true) { refreshPinSummary() }
                false
            } else {
                true
            }
        }

        pinPref?.setOnPreferenceClickListener {
            showSetPinDialog(enableOnSave = false) { refreshPinSummary() }
            true
        }
    }

    private fun showSetPinDialog(enableOnSave: Boolean, onUpdated: () -> Unit) {
        val context = requireContext()
        val prefs = PreferenceManager.getDefaultSharedPreferences(context)
        val hasPin = !prefs.getString(AppLockUtils.PREF_PIN_HASH, null).isNullOrBlank()

        fun dp(v: Int): Int = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            v.toFloat(),
            resources.displayMetrics
        ).toInt()

        val container = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(12), dp(24), dp(4))
        }

        fun buildPinField(hintRes: Int): EditText = EditText(context).apply {
            setHint(hintRes)
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            filters = arrayOf(InputFilter.LengthFilter(12))
        }

        val pinField = buildPinField(R.string.wa_applock_pin_hint)
        val confirmField = buildPinField(R.string.wa_applock_pin_confirm_hint).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = dp(12)
            }
        }

        container.addView(pinField)
        container.addView(confirmField)

        val builder = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.wa_applock_set_pin)
            .setView(container)
            .setPositiveButton(R.string.wa_applock_save, null)
            .setNegativeButton(android.R.string.cancel, null)

        if (hasPin) {
            builder.setNeutralButton(R.string.wa_applock_clear_pin) { _, _ ->
                prefs.edit {
                    remove(AppLockUtils.PREF_PIN_HASH)
                    putBoolean(AppLockUtils.PREF_ENABLED, false)
                }
                findPreference<MaterialSwitchPreference>(AppLockUtils.PREF_ENABLED)?.isChecked = false
                onUpdated()
            }
        }

        val dialog = builder.create()
        dialog.show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val pin = pinField.text?.toString().orEmpty()
            val confirm = confirmField.text?.toString().orEmpty()
            when {
                pin.length < 4 -> {
                    pinField.error = getString(R.string.wa_applock_pin_too_short)
                    pinField.requestFocus()
                }
                pin != confirm -> {
                    confirmField.error = getString(R.string.wa_applock_pin_mismatch)
                    confirmField.requestFocus()
                }
                else -> {
                    prefs.edit {
                        putString(AppLockUtils.PREF_PIN_HASH, AppLockUtils.sha256(pin))
                        if (enableOnSave) {
                            putBoolean(AppLockUtils.PREF_ENABLED, true)
                        }
                    }
                    if (enableOnSave) {
                        findPreference<MaterialSwitchPreference>(AppLockUtils.PREF_ENABLED)?.isChecked = true
                    }
                    onUpdated()
                    dialog.dismiss()
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        setDisplayHomeAsUpEnabled(false)
    }

    @Suppress("DEPRECATION")
    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        println("onActivityResult: $requestCode $resultCode $data")
        if (requestCode == ContactPickerPreference.REQUEST_CONTACT_PICKER && resultCode == Activity.RESULT_OK) {
            val key = data!!.getStringExtra("key") ?: return
            val preference = findPreference<Preference>(key) as? ContactPickerPreference
            preference?.handleActivityResult(requestCode, resultCode, data)
        }
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val activityIntent = activity?.intent
        val scrollToKey = activityIntent?.getStringExtra("scroll_to_preference")
        if (scrollToKey != null) {
            scrollToPreference(scrollToKey)
            activityIntent.removeExtra("scroll_to_preference")
        }
    }
}
